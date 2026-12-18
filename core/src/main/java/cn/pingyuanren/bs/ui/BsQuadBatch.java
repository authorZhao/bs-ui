/*
 * bs-ui — Bootstrap 风格的 libGDX Scene2D UI 组件库
 * Copyright (c) 2026 bs-ui contributors
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 *
 * Project home: https://github.com/authorZhao/bs-ui
 */
package cn.pingyuanren.bs.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Affine2;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Null;
import lombok.extern.slf4j.Slf4j;

/**
 * 能画 <b>GPU 距离场形状</b>的批处理器（照 GPUI 画四边形的路子），可以顶替 {@link SpriteBatch} 交给 {@code Stage}：
 * 贴图的字、九宫格照常画，圆角矩形、椭圆、扇形 / 环扇、裁成圆角的贴图这些形状<b>混在同一批顶点里一起画</b>，不切着色器、不多一次绘制。
 * 形状的边由片元着色器按"像素中心离边多远"算覆盖度，是一道一个屏幕像素宽的渐变——真曲线，多大的尺寸、什么界面比例、
 * 停在小数位置上都不出锯齿。
 *
 * <p>和 {@link BsQuad}（一块一块地借 SpriteBatch 画）的分别：那个适合一个窗口里几十块；这个是成片用的——
 * 所有按钮的底、一整张文本绘图。{@code BsQuad.roundRect} 碰到 BsQuadBatch 会直接走这儿。</p>
 *
 * <p>用法：</p>
 * <pre>{@code
 * stage = new Stage(new ScreenViewport(), new BsQuadBatch());     // 交给 Stage（没有 GL 的无头自检里别建它）
 * ...
 * if (batch instanceof BsQuadBatch quads) {
 *     quads.roundRect(x, y, w, h, 8f, fill, border, 1f);
 * }
 * }</pre>
 *
 * <p><b>换着色器</b>（{@link #setShader}）规矩同 SpriteBatch：先存旧的、set 新的、用完 set 回来都行——换着色器期间贴图走一份
 * 同 SpriteBatch 顶点格式的网格，给 SpriteBatch 写的着色器直接能用；形状还是用自己的着色器画，次序不变（2026-12-11 补，见那个方法的说明）。
 * <b>同 SpriteBatch 不一样的地方</b>只有一处：形状的颜色是明明白白给的，不乘 {@link #setColor} 的那个色。
 * 着色器编不过、网格建不出来的时候，它退成一个普通的 SpriteBatch：贴图照常画，形状不画。</p>
 *
 * @author authorZhao
 * @since 2026-12-11
 */
@Slf4j
public final class BsQuadBatch implements Batch {

    /** 一个顶点几个数：x、y、颜色（打包的）、u、v、形状参数 8 个、填充色（打包的）。 */
    static final int VERTEX_SIZE = 14;
    private static final int MAX_VERTICES = 16000;
    private static final int MAX_INDICES = MAX_VERTICES / 4 * 6;

    /** 形状的种类（顶点里"形状参数"的头一个数）：贴图、圆角矩形、椭圆、扇形 / 环扇、菱形、裁成圆角的贴图。 */
    static final int SPRITE = 0, ROUND_RECT = 1, OVAL = 2, SECTOR = 3, DIAMOND = 4, MASKED = 5;

    private static final String VERTEX = "attribute vec2 " + ShaderProgram.POSITION_ATTRIBUTE + ";\n" //
            + "attribute vec4 " + ShaderProgram.COLOR_ATTRIBUTE + ";\n" //
            + "attribute vec2 " + ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n" //
            + "attribute vec4 a_shape0;\n" //
            + "attribute vec4 a_shape1;\n" //
            + "attribute vec4 a_fill;\n" //
            + "uniform mat4 u_projTrans;\n" //
            + "varying vec4 v_color;\n"                                // 贴图的色 / 形状的边线色
            + "varying vec2 v_local;\n"                               // 贴图：贴图坐标；形状：离形状中心的横竖距离
            + "varying vec4 v_shape0;\n"                              // 种类、半宽、半高、圆角半径
            + "varying vec4 v_shape1;\n"                              // 边线粗细……；扇形：外半径、内半径、起始角、终止角；裁着画的贴图：x、y 是离中心的横竖距离
            + "varying vec4 v_fill;\n"                                // 形状的填充色
            + "void main() {\n" //
            + "  v_color = vec4(" + ShaderProgram.COLOR_ATTRIBUTE + ".rgb, " + ShaderProgram.COLOR_ATTRIBUTE + ".a * (255.0 / 254.0));\n" // 同 SpriteBatch 自己的着色器
            + "  v_fill = vec4(a_fill.rgb, a_fill.a * (255.0 / 254.0));\n" //
            + "  v_local = " + ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n" //
            + "  v_shape0 = a_shape0;\n" //
            + "  v_shape1 = a_shape1;\n" //
            + "  gl_Position = u_projTrans * vec4(" + ShaderProgram.POSITION_ATTRIBUTE + ", 0.0, 1.0);\n" //
            + "}\n";

    /** 片元着色器（GLSL ES 1.0 写的，桌面 / 安卓 / 网页都能编；不用导数扩展）。 */
    private static final String FRAGMENT = "#ifdef GL_ES\n" //
            + "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" //
            + "precision highp float;\n" //
            + "#else\n" //
            + "precision mediump float;\n" //
            + "#endif\n" //
            + "#endif\n" //
            + "varying vec4 v_color;\n" //
            + "varying vec2 v_local;\n" //
            + "varying vec4 v_shape0;\n" //
            + "varying vec4 v_shape1;\n" //
            + "varying vec4 v_fill;\n" //
            + "uniform sampler2D u_texture;\n" //
            + "uniform vec2 u_pixel;\n"                                // 一个屏幕像素在这批坐标里有多大（横、竖各一个数）
            + "\n" //
            + "// 被形状盖住了多少：像素的中心正好在边上算一半，往里、往外各半个像素是一道平的渐变\n" //
            + "float cover(float d) {\n" //
            + "  return clamp(0.5 - d / max(u_pixel.x, u_pixel.y), 0.0, 1.0);\n" //
            + "}\n" //
            + "\n" //
            + "// 点到椭圆边的一阶近似的距离（里头是负的 / 零，外头是正的）；ab 是半轴\n" //
            + "float ovalDistance(vec2 p, vec2 ab) {\n" //
            + "  float f = dot(p / ab, p / ab) - 1.0;\n" //
            + "  vec2 g = p / (ab * ab);\n" //
            + "  return f / max(2.0 * length(g), 0.0001);\n" //
            + "}\n" //
            + "\n" //
            + "void main() {\n" //
            + "  float kind = v_shape0.x;\n" //
            + "  if (kind < 0.5) {\n"                                  // 贴图
            + "    gl_FragColor = v_color * texture2D(u_texture, v_local);\n" //
            + "    return;\n" //
            + "  }\n" //
            + "  vec2 halfSize = v_shape0.yz;\n" //
            + "  float fill;\n" //
            + "  float inner = 1.0;\n"                                 // 边线里头的部分盖住了多少
            + "  vec4 tex = vec4(1.0);\n"                             // 裁着画的贴图才取样；别的形状乘 1 不变
            + "  if (kind < 1.5) {\n"                                  // 圆角矩形：v_shape0.w 圆角半径；v_shape1.x 边线粗细（0 = 没有）
            + "    vec2 q = abs(v_local) - halfSize + v_shape0.w;\n" //
            + "    float d = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - v_shape0.w;\n" // 同 GPUI 的 quad_sdf_impl
            + "    fill = cover(d);\n" //
            + "    if (v_shape1.x > 0.0) inner = cover(d + v_shape1.x);\n" //
            + "  } else if (kind < 2.5) {\n"                           // 椭圆：v_shape1.x 边线粗细（0 = 没有）
            + "    fill = cover(ovalDistance(v_local, halfSize));\n" //
            + "    if (v_shape1.x > 0.0) inner = cover(ovalDistance(v_local, max(halfSize - v_shape1.x, vec2(0.5, 0.5))));\n" //
            + "  } else if (kind < 3.5) {\n"                           // 扇形 / 环扇：圆心在这一块的正中；v_shape1 = (外半径, 内半径, 起始角, 终止角)
            + "    float len = length(v_local);\n" //
            + "    float d = max(len - v_shape1.x, v_shape1.y - len);\n" //
            + "    float sweep = min(v_shape1.w - v_shape1.z, 6.2831853);\n" //
            + "    float da = mod(atan(v_local.y, v_local.x) - v_shape1.z, 6.2831853);\n" // 离起始角多少（0～一圈）
            + "    float toSide = da <= sweep ? -min(da, sweep - da) : min(da - sweep, 6.2831853 - da);\n" // 在两条半径的里头是负的
            + "    fill = cover(max(d, toSide * len));\n" //
            + "  } else if (kind < 4.5) {\n"                           // 菱形：halfSize 是两条对角线的一半；v_shape1.x 边线粗细（0 = 没有）
            + "    vec2 q = abs(v_local);\n" //
            + "    float m = halfSize.x * halfSize.y / length(halfSize);\n" // 中心到斜边的距离
            + "    fill = cover((q.x / halfSize.x + q.y / halfSize.y - 1.0) / length(vec2(1.0 / halfSize.x, 1.0 / halfSize.y)));\n" // 到这个象限那条斜边的距离（里头是负的）
            + "    if (v_shape1.x > 0.0) {\n"                          // 里面的菱形：各条边往里挪一个线宽（按到中心的距离等比缩）
            + "      vec2 core = halfSize * max(0.0, 1.0 - v_shape1.x / m);\n" //
            + "      inner = core.x < 0.5 ? 0.0 : cover((q.x / core.x + q.y / core.y - 1.0) / length(vec2(1.0 / core.x, 1.0 / core.y)));\n" //
            + "    }\n" //
            + "  } else {\n"                                           // 裁成圆角的贴图（头像）：v_local 是贴图坐标；离中心的横竖距离在 v_shape1.x、v_shape1.y；v_shape0.w 圆角半径
            + "    vec2 q = abs(v_shape1.xy) - halfSize + v_shape0.w;\n" //
            + "    float d = min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - v_shape0.w;\n" // 同上面那个圆角矩形
            + "    fill = cover(d);\n" //
            + "    tex = texture2D(u_texture, v_local);\n" //
            + "  }\n" //
            + "  if (fill <= 0.0) discard;\n" //
            + "  vec4 c = mix(v_color, v_fill * tex, inner);\n"    // 边线上是边线的颜色，再往里是填充色（×贴图）
            + "  gl_FragColor = vec4(c.rgb, c.a * fill);\n" //
            + "}\n";

    private final Mesh mesh;
    private final ShaderProgram program;
    /** 这一批里一块贴图都没有（只有形状）的时候，取样器总得绑一张：一张 1×1 的白的。 */
    private final Texture white;
    /** 着色器编不过 / 网格建不出来的时候：贴图交给它，形状不画。 */
    private final SpriteBatch fallback;

    private final float[] vertices = new float[MAX_VERTICES * VERTEX_SIZE];
    /** 已经写到哪儿（按顶点里的数计）。 */
    private int idx;
    /**
     * 别人换上的着色器（{@link #setShader}），null = 用自己的。这种时候贴图走下面那份"同 SpriteBatch 的 5 个数"的顶点和网格：
     * 给 SpriteBatch 写的着色器认的是 a_position / a_color / a_texCoord0 三个属性，自己这份多出来的形状参数它没有
     * （libGDX 绑网格的时候按网格的每个属性去着色器里找，找不到名字就抛异常），而且形状顶点里放的是形状参数不是贴图坐标，给它也是乱的。
     */
    private ShaderProgram customShader;
    private Mesh spriteMesh;
    private static final int SPRITE_VERTEX_SIZE = 5;          // x、y、颜色、u、v
    private final float[] spriteVertices = new float[MAX_VERTICES * SPRITE_VERTEX_SIZE];
    private int spriteIdx;
    private final Matrix4 projectionMatrix = new Matrix4(), transformMatrix = new Matrix4(), combinedMatrix = new Matrix4();
    /** 一个屏幕像素在这批坐标里有多大。 */
    private float pixelX = 1f, pixelY = 1f;
    private final Color color = new Color(1f, 1f, 1f, 1f);
    private float colorPacked = Color.WHITE.toFloatBits();
    private Texture lastTexture = null;
    private boolean blendingDisabled = false;
    private boolean drawing = false;
    private int blendSrcFunc = GL20.GL_SRC_ALPHA, blendDstFunc = GL20.GL_ONE_MINUS_SRC_ALPHA;
    private int blendSrcFuncAlpha = GL20.GL_SRC_ALPHA, blendDstFuncAlpha = GL20.GL_ONE_MINUS_SRC_ALPHA;
    private int renderCalls, totalRenderCalls, maxQuadsInBatch;

    /**
     * 得在有 GL 的线程上调（要编译着色器、建网格）。没有 GL 的时候（无头自检里）它只攒顶点、不画，
     * {@link #shapesReady()} 照样是 true——给无头自检核对"每个数落在着色器要的格子里"用（gdx-md 的 {@code GpuShapesSelfCheck}）。
     *
     * <p><b>退路</b>：拿 {@code -Dbs.noQuadBatch=true} 起的话（哪个项目都认这一个开关），它就是一副普通的 SpriteBatch，
     * 贴图照常画、形状不画——界面上出了毛病拿它退回去。着色器编不过、网格建不出来的时候自动也是这样。</p>
     */
    public BsQuadBatch () {
        if (Gdx.gl20 == null) {
            program = null;
            mesh = null;
            spriteMesh = null;
            white = null;
            fallback = null;
            return;
        }
        if (Boolean.getBoolean("bs.noQuadBatch")) {
            program = null;
            mesh = null;
            spriteMesh = null;
            white = null;
            fallback = new SpriteBatch();
            return;
        }
        ShaderProgram compiled;
        try {
            compiled = new ShaderProgram(VERTEX, FRAGMENT);
            if (!compiled.isCompiled()) {
                log.warn("BsQuadBatch 的着色器编不过，贴图照常画、形状不画：{}", compiled.getLog());
                compiled.dispose();
                compiled = null;
            }
        } catch (Throwable t) {
            log.warn("BsQuadBatch 的着色器起不来，贴图照常画、形状不画", t);
            compiled = null;
        }
        Mesh built = null, sprites = null;
        Texture tex = null;
        if (compiled != null) {
            try {
                built = new Mesh(Gdx.gl30 != null ? Mesh.VertexDataType.VertexBufferObjectWithVAO : Mesh.VertexDataType.VertexBufferObject,
                        false, MAX_VERTICES, MAX_INDICES, attributes());
                short[] indices = new short[MAX_INDICES];
                for (int i = 0, j = 0; i < MAX_INDICES; i += 6, j += 4) {
                    indices[i] = (short) j;
                    indices[i + 1] = (short) (j + 1);
                    indices[i + 2] = (short) (j + 2);
                    indices[i + 3] = (short) (j + 2);
                    indices[i + 4] = (short) (j + 3);
                    indices[i + 5] = (short) j;
                }
                built.setIndices(indices);
                built.getIndexData().bind();                   // 先绑一回，把索引传上去（同 SpriteBatch）
                built.getIndexData().unbind();
                // 换着色器的时候贴图用的那份网格：同 SpriteBatch 的顶点格式
                sprites = new Mesh(Gdx.gl30 != null ? Mesh.VertexDataType.VertexBufferObjectWithVAO : Mesh.VertexDataType.VertexBufferObject,
                        false, MAX_VERTICES, MAX_INDICES, spriteAttributes());
                sprites.setIndices(indices);
                sprites.getIndexData().bind();
                sprites.getIndexData().unbind();
                Pixmap pix = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
                pix.drawPixel(0, 0, 0xffffffff);
                tex = new Texture(pix);
                pix.dispose();
            } catch (Throwable t) {
                log.warn("BsQuadBatch 的网格建不起来，贴图照常画、形状不画", t);
                if (built != null) built.dispose();
                if (sprites != null) sprites.dispose();
                built = null;
                sprites = null;
                compiled.dispose();
                compiled = null;
            }
        }
        program = compiled;
        mesh = built;
        spriteMesh = sprites;
        white = tex;
        fallback = compiled == null ? new SpriteBatch() : null;
        projectionMatrix.setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    private static VertexAttribute[] attributes () {
        return new VertexAttribute[]{
                new VertexAttribute(Usage.Position, 2, ShaderProgram.POSITION_ATTRIBUTE),
                new VertexAttribute(Usage.ColorPacked, 4, ShaderProgram.COLOR_ATTRIBUTE),
                new VertexAttribute(Usage.TextureCoordinates, 2, ShaderProgram.TEXCOORD_ATTRIBUTE + "0"),
                new VertexAttribute(Usage.Generic, 4, "a_shape0"),
                new VertexAttribute(Usage.Generic, 4, "a_shape1"),
                new VertexAttribute(Usage.ColorPacked, 4, "a_fill")};
    }

    /** 同 SpriteBatch 自己的那三个属性（次序也同）：给 SpriteBatch 写的着色器直接能用。 */
    private static VertexAttribute[] spriteAttributes () {
        return new VertexAttribute[]{
                new VertexAttribute(Usage.Position, 2, ShaderProgram.POSITION_ATTRIBUTE),
                new VertexAttribute(Usage.ColorPacked, 4, ShaderProgram.COLOR_ATTRIBUTE),
                new VertexAttribute(Usage.TextureCoordinates, 2, ShaderProgram.TEXCOORD_ATTRIBUTE + "0")};
    }

    /** 形状画不画得了（着色器编过了、网格建成了）。 */
    public boolean shapesReady () {
        return fallback == null;
    }

    // ===================== 形状 =====================

    /** 圆角矩形，铺满。{@code radius} 超过短边的一半按一半算（等于一半就是胶囊）。 */
    public void roundRect (float x, float y, float width, float height, float radius, Color fill) {
        roundRect(x, y, width, height, radius, fill, null, 0f);
    }

    /**
     * 圆角矩形：{@code fill} 铺满（null = 不铺）；{@code border} 不是 null、{@code borderWidth} 大于 0 的时候外面再描一圈这么粗的边线。
     * 坐标是这一批现在的坐标，{@code (x, y)} 是左下角。
     */
    public void roundRect (float x, float y, float width, float height, float radius, Color fill, Color border, float borderWidth) {
        if (fallback != null) return;
        boolean outlined = border != null && borderWidth > 0f;
        if (fill == null && !outlined) return;
        float w = Math.max(1f, width), h = Math.max(1f, height);
        float r = Math.min(Math.max(0f, radius), Math.min(w, h) / 2f);
        shape(ROUND_RECT, x, y, w, h, r, outlined ? borderWidth : 0f, 0f, 0f, 0f, fill, border);
    }

    /** 椭圆（宽高一样就是圆）：{@code fill}、{@code border} 的规矩同 {@link #roundRect}。 */
    public void oval (float x, float y, float width, float height, Color fill, Color border, float borderWidth) {
        if (fallback != null) return;
        boolean outlined = border != null && borderWidth > 0f;
        if (fill == null && !outlined) return;
        float w = Math.max(1f, width), h = Math.max(1f, height);
        float bw = Math.min(outlined ? borderWidth : 0f, Math.min(w, h) / 2f);
        shape(OVAL, x, y, w, h, 0f, bw, 0f, 0f, 0f, fill, border);
    }

    /**
     * 菱形（流程图里"判断"那种框）：四个尖在 {@code (x, y + h / 2)}、{@code (x + w / 2, y + h)}、{@code (x + w, y + h / 2)}、
     * {@code (x + w / 2, y)}。{@code fill}、{@code border} 的规矩同 {@link #roundRect}：边线压在外沿上、居中，
     * 所以 {@code (x, y, w, h)} 要连边线一起算（外面那圈的四个尖）。
     */
    public void diamond (float x, float y, float width, float height, Color fill, Color border, float borderWidth) {
        if (fallback != null) return;
        boolean outlined = border != null && borderWidth > 0f;
        if (fill == null && !outlined) return;
        float w = Math.max(1f, width), h = Math.max(1f, height);
        shape(DIAMOND, x, y, w, h, 0f, outlined ? borderWidth : 0f, 0f, 0f, 0f, fill, border);
    }

    /**
     * 扇形（饼图的一块，{@code innerRadius} 给 0）或者环上的一段弧（{@code innerRadius} 大于 0），只铺满。
     * 这一块是以 {@code (x, y)} 为左下角的正方形（边长 {@code size}），圆心在它的正中；
     * 两个半径、起始角、终止角都是弧度，逆时针增加，0 在正右。
     */
    public void sector (float x, float y, float size, float outerRadius, float innerRadius, float fromAngle, float toAngle, Color fill) {
        if (fallback != null || fill == null) return;
        // 四个参数挨着放进第二组：外半径、内半径、起始角、终止角（着色器就是这么读的）。
        // 12-11 头一回这儿多塞了一个 0，外半径成了 0——饼图整个没了、加载器和环形进度条的弧也没了
        shape(SECTOR, x, y, size, size, 0f, Math.max(0f, outerRadius), Math.max(0f, innerRadius), fromAngle, toAngle, fill, null);
    }

    /**
     * 环上顺时针扫过去的一段弧（加载器、环形进度条用的）。圆心在以 {@code (x, y)} 为左下角、边长 {@code size} 的正方形的正中，
     * {@code size} 得装得下整圈；{@code radius} 是弧的中线离圆心多远，{@code thickness} 是粗细；
     * {@code startDeg} 是起始角（90 = 顶部），{@code sweepDeg} 是扫过多少度（正值顺时针，同 {@code BsShapeDraw.drawRingArc} 的规矩）。
     */
    public void ringArc (float x, float y, float size, float radius, float thickness, float startDeg, float sweepDeg, Color fill) {
        if (fallback != null || fill == null || sweepDeg <= 0f || thickness <= 0f) return;
        // 顺时针扫 sweep：换成逆时针的说法是从 (起始 − sweep) 到 起始
        float from = (float) Math.toRadians(startDeg - Math.min(sweepDeg, 360f));
        float to = (float) Math.toRadians(startDeg);
        shape(SECTOR, x, y, size, size, 0f, Math.max(0f, radius + thickness / 2f), Math.max(0f, radius - thickness / 2f), from, to, fill, null);
    }

    /**
     * 一块贴图裁成圆角矩形（{@code radius} 取短边的一半就是正圆）：头像用（2026-12-18）。贴图按"铺满"摆——宽高比和这一块不一样的时候
     * 居中裁掉多出来的，不拉伸。边由片元着色器按离边多远算覆盖度，是一道一屏幕像素宽的渐变。
     * 坐标是这一批现在的坐标，{@code (x, y)} 是左下角；{@code tint} 乘在贴图上（null = 不乘）。
     * 同贴图一样，换贴图就先把攒着的画掉。{@link BsQuad#roundImage} 碰到这一批会直接走到这儿。
     */
    public void roundImage (TextureRegion region, float x, float y, float width, float height, float radius, @Null Color tint) {
        if (fallback != null) return;
        checkDrawing();
        if (customShader != null) {
            // 换着色器的时候：同 shape()——先把别人着色器的那一批贴图画掉，换回自己的画这一块、马上画出去，再换回去。次序不变
            ShaderProgram other = customShader;
            flush();
            customShader = null;
            roundImage(region, x, y, width, height, radius, tint);
            flush();
            customShader = other;
            if (Gdx.gl20 != null) bindCurrent();
            return;
        }
        beforeSprite(region.getTexture());             // 换贴图就先画掉；攒到头也画掉
        float w = Math.max(1f, width), h = Math.max(1f, height);
        float r = Math.min(Math.max(0f, radius), Math.min(w, h) / 2f);
        // 这一块比形状四面各多留一圈（同别的形状）；多留的地方贴图坐标伸到贴图外头，靠边缘钳制，反正在形状外头、画不着
        float pad = Math.max(1f, 2f * Math.max(pixelX, pixelY));
        float hw = w / 2f, hh = h / 2f;
        float[] uv = coverUv(region, w, h, pad);
        float ink = (tint != null ? tint : Color.WHITE).toFloatBits();
        // 同贴图的四个角：左下、左上、右上、右下。着色器对这种形状把"离中心的横竖距离"那两格当贴图坐标读，
        // 真正离中心的距离放进第二组的前两格
        int i = idx;
        i = corner(i, x - pad, y - pad, uv[0], uv[1], MASKED, hw, hh, r, -hw - pad, -hh - pad, 0f, 0f, ink, ink);
        i = corner(i, x - pad, y + h + pad, uv[2], uv[3], MASKED, hw, hh, r, -hw - pad, hh + pad, 0f, 0f, ink, ink);
        i = corner(i, x + w + pad, y + h + pad, uv[4], uv[5], MASKED, hw, hh, r, hw + pad, hh + pad, 0f, 0f, ink, ink);
        i = corner(i, x + w + pad, y - pad, uv[6], uv[7], MASKED, hw, hh, r, hw + pad, -hh - pad, 0f, 0f, ink, ink);
        idx = i;
    }

    /**
     * 一块贴图按"铺满"摆进 {@code w × h} 的一块里时，四个角的贴图坐标：左下、左上、右上、右下各一对（u、v）。
     * 贴图的宽高比和这一块不一样就居中裁掉多出来的。这一块比形状四面各多留 {@code pad}，多留的地方坐标伸到贴图外头，靠边缘钳制。
     * 返回的是一份共用的临时数组（每帧每个头像都要算一回，别攒垃圾）：用的人算完马上取走，别留着。
     */
    private static final float[] UV = new float[8];

    static float[] coverUv (TextureRegion region, float w, float h, float pad) {
        float rw = Math.max(1, region.getRegionWidth()), rh = Math.max(1, region.getRegionHeight());
        float vw = rw, vh = rh;                        // 用得上源图的多大一块（宽高比同这一块）
        if (rw * h > rh * w) vw = rh * w / h;          // 源图相对更宽：左右各裁一点
        else vh = rw * h / w;                          // 源图相对更高：上下各裁一点
        // 一个纹素在贴图坐标里多大：从源图的底边到顶边是 getV2() → getV()（同 SpriteBatch 画 TextureRegion 的规矩）
        float du = (region.getU2() - region.getU()) / rw, dv = (region.getV() - region.getV2()) / rh;
        float cu = (region.getU() + region.getU2()) / 2f, cv = (region.getV() + region.getV2()) / 2f;
        float ex = (w / 2f + pad) / w * vw;            // 角上离中心多少个纹素
        float ey = (h / 2f + pad) / h * vh;
        float l = cu - ex * du, r = cu + ex * du, b = cv - ey * dv, t = cv + ey * dv;
        UV[0] = l; UV[1] = b;                          // 左下
        UV[2] = l; UV[3] = t;                          // 左上
        UV[4] = r; UV[5] = t;                          // 右上
        UV[6] = r; UV[7] = b;                          // 右下
        return UV;
    }

    /**
     * 往顶点里写一块形状的四个顶点。{@code r} 放在第一组的末尾；{@code p4}～{@code p7} 是第二组的四个数
     * （圆角矩形、椭圆、菱形只用 {@code p4} = 边线粗细；扇形 / 环扇四个都用：外半径、内半径、起始角、终止角）。
     */
    private void shape (int kind, float x, float y, float w, float h, float r, float p4, float p5, float p6, float p7,
                        Color fill, Color border) {
        checkDrawing();
        if (customShader != null) {
            // 换着色器的时候要画形状：先把别人着色器的那一批贴图画掉，换回自己的画这一块、马上画出去，再换回去——先后的次序不变
            ShaderProgram other = customShader;
            flush();
            customShader = null;
            shape(kind, x, y, w, h, r, p4, p5, p6, p7, fill, border);
            flush();
            customShader = other;
            if (Gdx.gl20 != null) bindCurrent();
            return;
        }
        if (idx + 4 * VERTEX_SIZE > vertices.length) flush();
        // 这一块比形状四面各多留一圈：边上那一像素有一半落在形状外头，不给它留地方就画不着
        float pad = Math.max(1f, 2f * Math.max(pixelX, pixelY));
        float hw = w / 2f, hh = h / 2f;
        float edge = (border != null ? border : fill).toFloatBits();
        // 不铺底、只描边的（边框、悬停的亮边、双圈）：边线里侧晕开的那一段取边线的颜色、透明度算 0。
        // 以前这儿给的是 0（透明的黑）：着色器按 inner 在边线色和填充色之间混，颜色跟着往黑上走、透明度也跟着往下掉，
        // 混出来等于把边线色乘了两遍——边线里侧那一行比周围的底色还暗一截（2026-12-12 gdx-md 查悬停亮边的真像素看出来的）
        float inside = fill != null ? fill.toFloatBits() : border != null ? Color.toFloatBits(border.r, border.g, border.b, 0f) : 0f;
        int i = idx;
        i = corner(i, x - pad, y - pad, -hw - pad, -hh - pad, kind, hw, hh, r, p4, p5, p6, p7, edge, inside);
        i = corner(i, x + w + pad, y - pad, hw + pad, -hh - pad, kind, hw, hh, r, p4, p5, p6, p7, edge, inside);
        i = corner(i, x + w + pad, y + h + pad, hw + pad, hh + pad, kind, hw, hh, r, p4, p5, p6, p7, edge, inside);
        corner(i, x - pad, y + h + pad, -hw - pad, hh + pad, kind, hw, hh, r, p4, p5, p6, p7, edge, inside);
        idx = i + VERTEX_SIZE;
    }

    /**
     * 写一个顶点。{@code lx}、{@code ly} 那两格：别的形状放的是离中心的横竖距离，裁着画的贴图（{@link #MASKED}）放着<u>贴图坐标</u>——
     * 着色器对那种形状按贴图坐标读这两格，离中心的距离改放第二组的前两格（{@code p4}、{@code p5}）。
     */
    private int corner (int i, float px, float py, float lx, float ly, int kind, float hw, float hh, float r,
                        float p4, float p5, float p6, float p7, float edge, float inside) {
        float[] v = vertices;
        v[i] = px;
        v[i + 1] = py;
        v[i + 2] = edge;
        v[i + 3] = lx;
        v[i + 4] = ly;
        v[i + 5] = kind;
        v[i + 6] = hw;
        v[i + 7] = hh;
        v[i + 8] = r;
        v[i + 9] = p4;
        v[i + 10] = p5;
        v[i + 11] = p6;
        v[i + 12] = p7;
        v[i + 13] = inside;
        return i + VERTEX_SIZE;
    }

    // ===================== 贴图（同 SpriteBatch） =====================

    private void checkDrawing () {
        if (!drawing) throw new IllegalStateException("BsQuadBatch.begin must be called before draw.");
    }

    private void switchTexture (Texture texture) {
        flush();
        lastTexture = texture;
    }

    private void beforeSprite (Texture texture) {
        if (texture != lastTexture) switchTexture(texture);
        else if (customShader != null ? spriteIdx + 4 * SPRITE_VERTEX_SIZE > spriteVertices.length
                : idx + 4 * VERTEX_SIZE > vertices.length) flush();   // 攒到头了（原样的顶点一次只进一个，可能停在半块上）
    }

    /** 写一个贴图的顶点：换着色器的时候按 SpriteBatch 的 5 个数写，平常按自己这份 14 个数写。 */
    private int vertex (int i, float x, float y, float u, float v) {
        float[] vertices = this.vertices;
        if (customShader != null) {
            vertices = spriteVertices;
            vertices[i] = x;
            vertices[i + 1] = y;
            vertices[i + 2] = colorPacked;
            vertices[i + 3] = u;
            vertices[i + 4] = v;
            return i + SPRITE_VERTEX_SIZE;
        }
        vertices[i] = x;
        vertices[i + 1] = y;
        vertices[i + 2] = colorPacked;
        vertices[i + 3] = u;
        vertices[i + 4] = v;
        vertices[i + 5] = SPRITE;                 // 形状种类：贴图。别的形状参数着色器不看，留着上一轮的数不要紧
        return i + VERTEX_SIZE;
    }

    /** 四个角（左下、右上、右下……按给下来的次序）：两块三角形 (0, 1, 2)、(2, 3, 0)。 */
    private void quad (Texture texture, float x1, float y1, float u1, float v1, float x2, float y2, float u2, float v2,
                       float x3, float y3, float u3, float v3, float x4, float y4, float u4, float v4) {
        beforeSprite(texture);
        boolean custom = customShader != null;
        int i = custom ? spriteIdx : idx;
        i = vertex(i, x1, y1, u1, v1);
        i = vertex(i, x2, y2, u2, v2);
        i = vertex(i, x3, y3, u3, v3);
        vertex(i, x4, y4, u4, v4);
        if (custom) spriteIdx = i + SPRITE_VERTEX_SIZE;
        else idx = i + VERTEX_SIZE;
    }

    @Override
    public void draw (Texture texture, float x, float y, float originX, float originY, float width, float height, float scaleX,
                      float scaleY, float rotation, int srcX, int srcY, int srcWidth, int srcHeight, boolean flipX, boolean flipY) {
        if (fallback != null) {
            fallback.draw(texture, x, y, originX, originY, width, height, scaleX, scaleY, rotation, srcX, srcY, srcWidth, srcHeight, flipX, flipY);
            return;
        }
        checkDrawing();
        float worldOriginX = x + originX, worldOriginY = y + originY;
        float fx = -originX, fy = -originY, fx2 = width - originX, fy2 = height - originY;
        if (scaleX != 1 || scaleY != 1) {
            fx *= scaleX;
            fy *= scaleY;
            fx2 *= scaleX;
            fy2 *= scaleY;
        }
        float x1, y1, x2, y2, x3, y3, x4, y4;
        if (rotation != 0) {
            float cos = MathUtils.cosDeg(rotation), sin = MathUtils.sinDeg(rotation);
            x1 = cos * fx - sin * fy;
            y1 = sin * fx + cos * fy;
            x2 = cos * fx - sin * fy2;
            y2 = sin * fx + cos * fy2;
            x3 = cos * fx2 - sin * fy2;
            y3 = sin * fx2 + cos * fy2;
            x4 = x1 + (x3 - x2);
            y4 = y3 - (y2 - y1);
        } else {
            x1 = fx;
            y1 = fy;
            x2 = fx;
            y2 = fy2;
            x3 = fx2;
            y3 = fy2;
            x4 = fx2;
            y4 = fy;
        }
        float u = srcX / texture.getWidth(), v = (srcY + srcHeight) / (float) texture.getHeight();
        float u2 = (srcX + srcWidth) / (float) texture.getWidth(), v2 = srcY / (float) texture.getHeight();
        if (flipX) {
            float tmp = u;
            u = u2;
            u2 = tmp;
        }
        if (flipY) {
            float tmp = v;
            v = v2;
            v2 = tmp;
        }
        quad(texture, x1 + worldOriginX, y1 + worldOriginY, u, v, x2 + worldOriginX, y2 + worldOriginY, u, v2,
                x3 + worldOriginX, y3 + worldOriginY, u2, v2, x4 + worldOriginX, y4 + worldOriginY, u2, v);
    }

    @Override
    public void draw (Texture texture, float x, float y, float width, float height, int srcX, int srcY, int srcWidth, int srcHeight,
                      boolean flipX, boolean flipY) {
        if (fallback != null) {
            fallback.draw(texture, x, y, width, height, srcX, srcY, srcWidth, srcHeight, flipX, flipY);
            return;
        }
        checkDrawing();
        float u = srcX / texture.getWidth(), v = (srcY + srcHeight) / (float) texture.getHeight();
        float u2 = (srcX + srcWidth) / (float) texture.getWidth(), v2 = srcY / (float) texture.getHeight();
        if (flipX) {
            float tmp = u;
            u = u2;
            u2 = tmp;
        }
        if (flipY) {
            float tmp = v;
            v = v2;
            v2 = tmp;
        }
        float fx2 = x + width, fy2 = y + height;
        quad(texture, x, y, u, v, x, fy2, u, v2, fx2, fy2, u2, v2, fx2, y, u2, v);
    }

    @Override
    public void draw (Texture texture, float x, float y, int srcX, int srcY, int srcWidth, int srcHeight) {
        draw(texture, x, y, srcWidth, srcHeight, srcX, srcY, srcWidth, srcHeight, false, false);
    }

    @Override
    public void draw (Texture texture, float x, float y, float width, float height, float u, float v, float u2, float v2) {
        if (fallback != null) {
            fallback.draw(texture, x, y, width, height, u, v, u2, v2);
            return;
        }
        checkDrawing();
        float fx2 = x + width, fy2 = y + height;
        quad(texture, x, y, u, v, x, fy2, u, v2, fx2, fy2, u2, v2, fx2, y, u2, v);
    }

    @Override
    public void draw (Texture texture, float x, float y) {
        draw(texture, x, y, texture.getWidth(), texture.getHeight());
    }

    @Override
    public void draw (Texture texture, float x, float y, float width, float height) {
        draw(texture, x, y, width, height, 0f, 1f, 1f, 0f);
    }

    /** 顶点是一组一组的 x、y、颜色、u、v（同 Sprite、TextureRegion 那一套）。 */
    @Override
    public void draw (Texture texture, float[] spriteVertices, int offset, int count) {
        if (fallback != null) {
            fallback.draw(texture, spriteVertices, offset, count);
            return;
        }
        checkDrawing();
        if (texture != lastTexture) switchTexture(texture);
        if (customShader != null) {
            // 换着色器的时候顶点格式同 SpriteBatch：整段照抄（同 SpriteBatch 自己的写法）
            int length = this.spriteVertices.length;
            int remaining = length - spriteIdx;
            if (remaining == 0) {
                flush();
                remaining = length;
            }
            int copy = Math.min(remaining, count);
            System.arraycopy(spriteVertices, offset, this.spriteVertices, spriteIdx, copy);
            spriteIdx += copy;
            count -= copy;
            while (count > 0) {
                offset += copy;
                flush();
                copy = Math.min(length, count);
                System.arraycopy(spriteVertices, offset, this.spriteVertices, 0, copy);
                spriteIdx += copy;
                count -= copy;
            }
            return;
        }
        int end = offset + count - 4;
        for (int at = offset; at <= end; at += 5) {
            if (idx == vertices.length) flush();
            int i = idx;
            float[] vertices = this.vertices;
            vertices[i] = spriteVertices[at];
            vertices[i + 1] = spriteVertices[at + 1];
            vertices[i + 2] = spriteVertices[at + 2];
            vertices[i + 3] = spriteVertices[at + 3];
            vertices[i + 4] = spriteVertices[at + 4];
            vertices[i + 5] = SPRITE;
            idx = i + VERTEX_SIZE;
        }
    }

    @Override
    public void draw (TextureRegion region, float x, float y) {
        draw(region, x, y, region.getRegionWidth(), region.getRegionHeight());
    }

    @Override
    public void draw (TextureRegion region, float x, float y, float width, float height) {
        if (fallback != null) {
            fallback.draw(region, x, y, width, height);
            return;
        }
        checkDrawing();
        float fx2 = x + width, fy2 = y + height;
        float u = region.getU(), v = region.getV2(), u2 = region.getU2(), v2 = region.getV();
        quad(region.getTexture(), x, y, u, v, x, fy2, u, v2, fx2, fy2, u2, v2, fx2, y, u2, v);
    }

    @Override
    public void draw (TextureRegion region, float x, float y, float originX, float originY, float width, float height,
                      float scaleX, float scaleY, float rotation) {
        if (fallback != null) {
            fallback.draw(region, x, y, originX, originY, width, height, scaleX, scaleY, rotation);
            return;
        }
        checkDrawing();
        float worldOriginX = x + originX, worldOriginY = y + originY;
        float fx = -originX, fy = -originY, fx2 = width - originX, fy2 = height - originY;
        if (scaleX != 1 || scaleY != 1) {
            fx *= scaleX;
            fy *= scaleY;
            fx2 *= scaleX;
            fy2 *= scaleY;
        }
        float x1, y1, x2, y2, x3, y3, x4, y4;
        if (rotation != 0) {
            float cos = MathUtils.cosDeg(rotation), sin = MathUtils.sinDeg(rotation);
            x1 = cos * fx - sin * fy;
            y1 = sin * fx + cos * fy;
            x2 = cos * fx - sin * fy2;
            y2 = sin * fx + cos * fy2;
            x3 = cos * fx2 - sin * fy2;
            y3 = sin * fx2 + cos * fy2;
            x4 = x1 + (x3 - x2);
            y4 = y3 - (y2 - y1);
        } else {
            x1 = fx;
            y1 = fy;
            x2 = fx;
            y2 = fy2;
            x3 = fx2;
            y3 = fy2;
            x4 = fx2;
            y4 = fy;
        }
        float u = region.getU(), v = region.getV2(), u2 = region.getU2(), v2 = region.getV();
        quad(region.getTexture(), x1 + worldOriginX, y1 + worldOriginY, u, v, x2 + worldOriginX, y2 + worldOriginY, u, v2,
                x3 + worldOriginX, y3 + worldOriginY, u2, v2, x4 + worldOriginX, y4 + worldOriginY, u2, v);
    }

    @Override
    public void draw (TextureRegion region, float x, float y, float originX, float originY, float width, float height,
                      float scaleX, float scaleY, float rotation, boolean clockwise) {
        if (fallback != null) {
            fallback.draw(region, x, y, originX, originY, width, height, scaleX, scaleY, rotation, clockwise);
            return;
        }
        checkDrawing();
        float worldOriginX = x + originX, worldOriginY = y + originY;
        float fx = -originX, fy = -originY, fx2 = width - originX, fy2 = height - originY;
        if (scaleX != 1 || scaleY != 1) {
            fx *= scaleX;
            fy *= scaleY;
            fx2 *= scaleX;
            fy2 *= scaleY;
        }
        float p1x = fx, p1y = fy, p2x = fx, p2y = fy2, p3x = fx2, p3y = fy2, p4x = fx2, p4y = fy;
        float x1, y1, x2, y2, x3, y3, x4, y4;
        if (rotation != 0) {
            float cos = MathUtils.cosDeg(rotation), sin = MathUtils.sinDeg(rotation);
            x1 = cos * p1x - sin * p1y;
            y1 = sin * p1x + cos * p1y;
            x2 = cos * p2x - sin * p2y;
            y2 = sin * p2x + cos * p2y;
            x3 = cos * p3x - sin * p3y;
            y3 = sin * p3x + cos * p3y;
            x4 = x1 + (x3 - x2);
            y4 = y3 - (y2 - y1);
        } else {
            x1 = p1x;
            y1 = p1y;
            x2 = p2x;
            y2 = p2y;
            x3 = p3x;
            y3 = p3y;
            x4 = p4x;
            y4 = p4y;
        }
        float u1, v1, u2, v2, u3, v3, u4, v4;
        if (clockwise) {
            u1 = region.getU2();
            v1 = region.getV2();
            u2 = region.getU();
            v2 = region.getV2();
            u3 = region.getU();
            v3 = region.getV();
            u4 = region.getU2();
            v4 = region.getV();
        } else {
            u1 = region.getU();
            v1 = region.getV();
            u2 = region.getU2();
            v2 = region.getV();
            u3 = region.getU2();
            v3 = region.getV2();
            u4 = region.getU();
            v4 = region.getV2();
        }
        quad(region.getTexture(), x1 + worldOriginX, y1 + worldOriginY, u1, v1, x2 + worldOriginX, y2 + worldOriginY, u2, v2,
                x3 + worldOriginX, y3 + worldOriginY, u3, v3, x4 + worldOriginX, y4 + worldOriginY, u4, v4);
    }

    @Override
    public void draw (TextureRegion region, float width, float height, Affine2 transform) {
        if (fallback != null) {
            fallback.draw(region, width, height, transform);
            return;
        }
        checkDrawing();
        float x1 = transform.m02, y1 = transform.m12;
        float x2 = transform.m01 * height + transform.m02, y2 = transform.m11 * height + transform.m12;
        float x3 = transform.m00 * width + transform.m01 * height + transform.m02;
        float y3 = transform.m10 * width + transform.m11 * height + transform.m12;
        float x4 = transform.m00 * width + transform.m02, y4 = transform.m10 * width + transform.m12;
        float u = region.getU(), v = region.getV2(), u2 = region.getU2(), v2 = region.getV();
        quad(region.getTexture(), x1, y1, u, v, x2, y2, u, v2, x3, y3, u2, v2, x4, y4, u2, v);
    }

    // ===================== 一批的起落 =====================

    @Override
    public void begin () {
        if (fallback != null) {
            fallback.begin();
            return;
        }
        if (drawing) throw new IllegalStateException("BsQuadBatch.end must be called before begin.");
        renderCalls = 0;
        if (Gdx.gl != null) Gdx.gl.glDepthMask(false);
        setupMatrices();
        bindCurrent();                                              // 同 SpriteBatch.begin：绑上现在该用的程序（自己的，或者 setShader 换上的）
        drawing = true;
    }

    @Override
    public void end () {
        if (fallback != null) {
            fallback.end();
            return;
        }
        if (!drawing) throw new IllegalStateException("BsQuadBatch.begin must be called before end.");
        if (idx > 0 || spriteIdx > 0) flush();
        lastTexture = null;
        drawing = false;
        if (Gdx.gl != null) {
            Gdx.gl.glDepthMask(true);
            if (isBlendingEnabled()) Gdx.gl.glDisable(GL20.GL_BLEND);
        }
    }

    /**
     * 把攒着的画出去：一回绘制，贴图和形状都在里头。换着色器的时候走 {@link #flushCustom()}。
     */
    @Override
    public void flush () {
        if (fallback != null) {
            fallback.flush();
            return;
        }
        if (customShader != null) {
            flushCustom();
            return;
        }
        if (idx == 0) return;
        if (program == null) {                                     // 没有 GL（无头自检）：攒着的顶点核过以后就这么扔了
            idx = 0;
            return;
        }
        renderCalls++;
        totalRenderCalls++;
        int quads = idx / (4 * VERTEX_SIZE);
        if (quads > maxQuadsInBatch) maxQuadsInBatch = quads;
        (lastTexture != null ? lastTexture : white).bind();
        mesh.setVertices(vertices, 0, idx);
        applyBlend();
        program.bind();
        program.setUniformMatrix("u_projTrans", combinedMatrix);
        program.setUniformf("u_pixel", pixelX, pixelY);
        program.setUniformi("u_texture", 0);
        mesh.render(program, GL20.GL_TRIANGLES, 0, quads * 6);
        idx = 0;
    }

    /** 换着色器的那一批：SpriteBatch 格式的顶点，交给人家的着色器画（它的 uniform 在换上去的时候设过了）。 */
    private void flushCustom () {
        if (spriteIdx == 0) return;
        if (spriteMesh == null) {                                  // 没有 GL（无头自检）
            spriteIdx = 0;
            return;
        }
        renderCalls++;
        totalRenderCalls++;
        int quads = spriteIdx / (4 * SPRITE_VERTEX_SIZE);
        if (quads > maxQuadsInBatch) maxQuadsInBatch = quads;
        (lastTexture != null ? lastTexture : white).bind();
        spriteMesh.setVertices(spriteVertices, 0, spriteIdx);
        applyBlend();
        customShader.bind();
        spriteMesh.render(customShader, GL20.GL_TRIANGLES, 0, quads * 6);
        spriteIdx = 0;
    }

    /** 混合的开和函数（同 SpriteBatch.flush 里那几句）。 */
    private void applyBlend () {
        if (blendingDisabled) {
            Gdx.gl.glDisable(GL20.GL_BLEND);
        } else {
            Gdx.gl.glEnable(GL20.GL_BLEND);
            Gdx.gl.glBlendFuncSeparate(blendSrcFunc, blendDstFunc, blendSrcFuncAlpha, blendDstFuncAlpha);
        }
    }

    /** 绑上现在该用的程序、把矩阵给它（同 SpriteBatch 的 setupMatrices）。没有 GL 的时候什么都不做。 */
    private void bindCurrent () {
        if (Gdx.gl20 == null) return;
        if (customShader != null) {
            customShader.bind();
            customShader.setUniformMatrix("u_projTrans", combinedMatrix);
            customShader.setUniformi("u_texture", 0);
        } else if (program != null) {
            program.bind();
            program.setUniformMatrix("u_projTrans", combinedMatrix);
            program.setUniformf("u_pixel", pixelX, pixelY);
            program.setUniformi("u_texture", 0);
        }
    }

    @Override
    public void setProjectionMatrix (Matrix4 projection) {
        if (fallback != null) {
            fallback.setProjectionMatrix(projection);
            return;
        }
        if (drawing) flush();
        projectionMatrix.set(projection);
        if (drawing) setupMatrices();
    }

    @Override
    public void setTransformMatrix (Matrix4 transform) {
        if (fallback != null) {
            fallback.setTransformMatrix(transform);
            return;
        }
        if (drawing) flush();
        transformMatrix.set(transform);
        if (drawing) setupMatrices();
    }

    /** 合起来两套矩阵，顺便算出"一个屏幕像素在这批坐标里有多大"（祖先的缩放和旋转、帧缓冲比窗口大都在里头）。 */
    private void setupMatrices () {
        combinedMatrix.set(projectionMatrix).mul(transformMatrix);
        float[] c = combinedMatrix.val, p = projectionMatrix.val, t = transformMatrix.val;
        float sx, sy;
        if (Gdx.graphics == null || Gdx.graphics.getWidth() <= 0) {
            // 没有屏幕（无头自检）：只求有个数
            sx = Math.abs(p[Matrix4.M00]) < 1e-6f ? 1f : (float) Math.hypot(c[Matrix4.M00], c[Matrix4.M10]) / Math.abs(p[Matrix4.M00]);
            sy = Math.abs(p[Matrix4.M11]) < 1e-6f ? 1f : (float) Math.hypot(c[Matrix4.M01], c[Matrix4.M11]) / Math.abs(p[Matrix4.M11]);
        } else {
            // 这一批的 x 方向、y 方向（变换矩阵的两列）各在帧缓冲上占多少像素：一个 batch 单位在 x / y 上先是 p00 / p11 个 NDC，
            // 一个 NDC 是半个屏幕。2026-12-18 改：以前拿合起来的矩阵两列各除以 p00 / p11，那只在变换里没有旋转的时候对——
            // 转了以后两列混在一起除，窗口不是正方形的话横竖两个数都偏（带旋转的头像），抗锯齿那道渐变跟着变宽 / 变窄。
            // 变换里没有旋转、投影就是窗口那么大的时候，算出来同以前一样
            float halfW = (float) Gdx.graphics.getBackBufferWidth() / 2f, halfH = (float) Gdx.graphics.getBackBufferHeight() / 2f;
            float kx = Math.abs(p[Matrix4.M00]), ky = Math.abs(p[Matrix4.M11]);
            sx = kx < 1e-6f ? 1f : (float) Math.hypot(t[Matrix4.M00] * kx * halfW, t[Matrix4.M10] * ky * halfH);
            sy = ky < 1e-6f ? 1f : (float) Math.hypot(t[Matrix4.M01] * kx * halfW, t[Matrix4.M11] * ky * halfH);
        }
        pixelX = 1f / Math.max(sx, 1e-4f);
        pixelY = 1f / Math.max(sy, 1e-4f);
        if (drawing) bindCurrent();                                // 画着的时候换了矩阵：马上交给现在绑着的程序（换着色器的时候 flush 不再设它）
    }

    @Override
    public Matrix4 getProjectionMatrix () {
        return fallback != null ? fallback.getProjectionMatrix() : projectionMatrix;
    }

    @Override
    public Matrix4 getTransformMatrix () {
        return fallback != null ? fallback.getTransformMatrix() : transformMatrix;
    }

    // ===================== 颜色、混合、着色器 =====================

    @Override
    public void setColor (Color tint) {
        if (fallback != null) {
            fallback.setColor(tint);
            return;
        }
        color.set(tint);
        colorPacked = tint.toFloatBits();
    }

    @Override
    public void setColor (float r, float g, float b, float a) {
        if (fallback != null) {
            fallback.setColor(r, g, b, a);
            return;
        }
        color.set(r, g, b, a);
        colorPacked = color.toFloatBits();
    }

    @Override
    public Color getColor () {
        return fallback != null ? fallback.getColor() : color;
    }

    @Override
    public void setPackedColor (float packedColor) {
        if (fallback != null) {
            fallback.setPackedColor(packedColor);
            return;
        }
        Color.abgr8888ToColor(color, packedColor);
        colorPacked = packedColor;
    }

    @Override
    public float getPackedColor () {
        return fallback != null ? fallback.getPackedColor() : colorPacked;
    }

    @Override
    public void disableBlending () {
        if (fallback != null) {
            fallback.disableBlending();
            return;
        }
        if (blendingDisabled) return;
        flush();
        blendingDisabled = true;
    }

    @Override
    public void enableBlending () {
        if (fallback != null) {
            fallback.enableBlending();
            return;
        }
        enableBlending(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** 指定混合的函数并开混合（Batch 接口里没有它，留着给用惯了老版本 SpriteBatch 的人）。 */
    public void enableBlending (int srcFunc, int dstFunc, int srcFuncAlpha, int dstFuncAlpha) {
        if (fallback != null) {
            fallback.setBlendFunctionSeparate(srcFunc, dstFunc, srcFuncAlpha, dstFuncAlpha);
            fallback.enableBlending();
            return;
        }
        if (!blendingDisabled && blendSrcFunc == srcFunc && blendDstFunc == dstFunc && blendSrcFuncAlpha == srcFuncAlpha
                && blendDstFuncAlpha == dstFuncAlpha) return;
        flush();
        blendingDisabled = false;
        blendSrcFunc = srcFunc;
        blendDstFunc = dstFunc;
        blendSrcFuncAlpha = srcFuncAlpha;
        blendDstFuncAlpha = dstFuncAlpha;
    }

    @Override
    public void setBlendFunction (int srcFunc, int dstFunc) {
        if (fallback != null) {
            fallback.setBlendFunction(srcFunc, dstFunc);
            return;
        }
        setBlendFunctionSeparate(srcFunc, dstFunc, srcFunc, dstFunc);
    }

    @Override
    public void setBlendFunctionSeparate (int srcFuncColor, int dstFuncColor, int srcFuncAlpha, int dstFuncAlpha) {
        if (fallback != null) {
            fallback.setBlendFunctionSeparate(srcFuncColor, dstFuncColor, srcFuncAlpha, dstFuncAlpha);
            return;
        }
        if (blendSrcFunc == srcFuncColor && blendDstFunc == dstFuncColor && blendSrcFuncAlpha == srcFuncAlpha
                && blendDstFuncAlpha == dstFuncAlpha) return;
        flush();
        blendSrcFunc = srcFuncColor;
        blendDstFunc = dstFuncColor;
        blendSrcFuncAlpha = srcFuncAlpha;
        blendDstFuncAlpha = dstFuncAlpha;
    }

    @Override
    public int getBlendSrcFunc () {
        return fallback != null ? fallback.getBlendSrcFunc() : blendSrcFunc;
    }

    @Override
    public int getBlendDstFunc () {
        return fallback != null ? fallback.getBlendDstFunc() : blendDstFunc;
    }

    @Override
    public int getBlendSrcFuncAlpha () {
        return fallback != null ? fallback.getBlendSrcFuncAlpha() : blendSrcFuncAlpha;
    }

    @Override
    public int getBlendDstFuncAlpha () {
        return fallback != null ? fallback.getBlendDstFuncAlpha() : blendDstFuncAlpha;
    }

    /**
     * 换着色器，规矩同 SpriteBatch（2026-12-11 补。用户问："我先把旧的存住、set 新的，用完再 set 回来，有问题吗"——没问题；
     * 头一回我这儿是直接忽略的）：把攒着的先画掉，后头画的贴图就用它的；给它 null（或者 {@link #getShader()} 存下来的自己那一个）是换回来。
     *
     * <p>给它的着色器得是给 SpriteBatch 写的那种（{@code a_position} / {@code a_color} / {@code a_texCoord0}，
     * {@code u_projTrans}、{@code u_texture}）：换着色器的时候贴图走一份同 SpriteBatch 顶点格式的网格（见 {@link #customShader}），
     * 不是自己这份带形状参数的。换着色器期间要画形状（圆角矩形这些）的话，形状还是用自己的着色器画、画在它那一批贴图之后，
     * 然后接着用它的——先后的次序不变。</p>
     */
    @Override
    public void setShader (ShaderProgram shader) {
        if (fallback != null) {
            fallback.setShader(shader);
            return;
        }
        if (shader == program) shader = null;                      // getShader() 存下来的自己那一个：是换回来的意思
        if (shader == customShader) return;
        if (shader != null && Gdx.gl20 != null && !shader.isCompiled()) throw new IllegalArgumentException("shader not compiled");
        if (drawing) flush();
        customShader = shader;
        if (drawing) bindCurrent();
    }

    /** 现在用的是哪一个：{@link #setShader} 换上的；没换的话是自己这份（着色器编不过、退回 SpriteBatch 的时候是 SpriteBatch 的）。 */
    @Override
    public ShaderProgram getShader () {
        return fallback != null ? fallback.getShader() : customShader != null ? customShader : program;
    }

    @Override
    public boolean isBlendingEnabled () {
        return fallback != null ? fallback.isBlendingEnabled() : !blendingDisabled;
    }

    @Override
    public boolean isDrawing () {
        return fallback != null ? fallback.isDrawing() : drawing;
    }

    @Override
    public void dispose () {
        if (mesh != null) mesh.dispose();
        if (spriteMesh != null) spriteMesh.dispose();
        if (program != null) program.dispose();
        if (white != null) white.dispose();
        if (fallback != null) fallback.dispose();
    }

    /** 上一次 begin 以来画了几回。 */
    public int renderCalls () {
        return renderCalls;
    }

    /** 一回里最多画过多少块（贴图和形状都算）。 */
    public int maxQuadsInBatch () {
        return maxQuadsInBatch;
    }
}
