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
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Null;
import lombok.extern.slf4j.Slf4j;

/**
 * GPU 画的圆角矩形（照 GPUI 画四边形的路子）：不在 CPU 上栅格化成贴图，着色器按"这个像素的中心离形状的边多远"算它被盖住了多少，
 * 边上永远是一道一个屏幕像素宽的渐变——多大的尺寸、什么界面比例、停在小数位置上都不出锯齿。
 *
 * <p>背景：{@link BsSwitch} 以前拿 {@code ShapeRenderer} 画，圆是 20 段的折线拼的、又没有抗锯齿，滑块和轨道的两端是一格格的台阶，
 * 偏好设置里一排开关看着像马赛克（2026-12-11 用户拿 GPUI 的同一个界面比过）。</p>
 *
 * <p>用法（在 Actor 的 draw 里调；画不了会返回 false，调用的人走老画法）：
 * <pre>{@code
 * if (BsQuad.roundRect(batch, x, y, w, h, h / 2f, trackColor, null, 0f)) return;
 * // ……老画法
 * }</pre>
 *
 * <p>实现：借 {@link SpriteBatch} 自己的顶点格式，换上这儿的着色器画一块四边形（离中心的横竖距离由顶点的位置减去形状的中心算，贴图坐标留给贴图——
 * {@link #roundImage} 要把一块真贴图裁着画），画完换回它原来的着色器。每画一块要切换两回着色器（各引起一次 flush），所以它适合控件这种一个窗口里几十块的场合，
 * 不适合一帧成千上万块（那种得像 GPUI 一样把每块的数据放进顶点里一次画完）。调用以前 batch 上不能挂着别的着色器。
 * 没有 GL（无头自检）或者着色器编不过的时候 {@link #available()} 是 false。</p>
 *
 * @author authorZhao
 * @since 2026-12-11
 */
@Slf4j
public final class BsQuad {

    private BsQuad() {
    }

    /**
     * 顶点着色器：声明同 SpriteBatch 自己的那个（位置的 2 个分量、颜色的 4 个分量、贴图坐标 2 个分量），只是多传一样东西。
     * 三个属性都得真的用上：libGDX 绑顶点属性的时候，着色器里没有这个名字（没用上、被编译器去掉的也算）就抛异常。
     */
    private static final String VERTEX = "attribute vec4 " + ShaderProgram.POSITION_ATTRIBUTE + ";\n" //
            + "attribute vec4 " + ShaderProgram.COLOR_ATTRIBUTE + ";\n" //
            + "attribute vec2 " + ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n" //
            + "uniform mat4 u_projTrans;\n" //
            + "uniform vec2 u_center;\n"                              // 形状的中心（这一批的坐标）：顶点的位置减它就是离中心的横竖距离
            + "varying vec4 v_color;\n" //
            + "varying vec2 v_local;\n"                             // 离形状中心的横竖距离
            + "varying vec2 v_texCoord;\n"
            + "void main() {\n" //
            + "  v_color = " + ShaderProgram.COLOR_ATTRIBUTE + ";\n" //
            + "  v_color.a = v_color.a * (255.0 / 254.0);\n"       // 同 SpriteBatch 自己的着色器：顶点里的透明度是按 255 当 254 存的
            + "  v_local = " + ShaderProgram.POSITION_ATTRIBUTE + ".xy - u_center;\n"   // 2026-12-18 起用位置算：贴图坐标要留给贴图（头像那种裁着画的），不能兼着传位置。a_position 是 4 个分量，取前两个
            + "  v_texCoord = " + ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n" //
            + "  gl_Position = u_projTrans * " + ShaderProgram.POSITION_ATTRIBUTE + ";\n" //
            + "}\n";

    /**
     * 片元着色器：按离边的距离算覆盖度（GLSL ES 1.0 写的，桌面 / 安卓 / 网页都能编；不用导数扩展）。
     * {@code u_texture} 和 {@code u_projTrans} 是 SpriteBatch 每回换上这个着色器都要设的，少了名字它就抛异常
     * （2026-12-11 头一回就是这样栽的：libGDX 的 ShaderProgram 缺省是严格的）。
     */
    private static final String FRAGMENT = "#ifdef GL_ES\n" //
            + "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" //
            + "precision highp float;\n" //
            + "#else\n" //
            + "precision mediump float;\n" //
            + "#endif\n" //
            + "#endif\n" //
            + "varying vec4 v_color;\n" //
            + "varying vec2 v_local;\n" //
            + "varying vec2 v_texCoord;\n"
            + "uniform sampler2D u_texture;\n"                     // 取样一次再乘上去，纯白的贴图乘了不变（见 white）
            + "uniform vec2 u_half;\n"                             // 形状的半宽、半高
            + "uniform vec2 u_shape;\n"                            // x：圆角半径；y：边线的粗细（0 = 没有边线）
            + "uniform vec2 u_pixel;\n"                            // 一个屏幕像素在这一块的坐标里有多大（横、竖各一个数）
            + "uniform vec4 u_border;\n"                           // 边线的颜色
            + "\n" //
            + "// 点到圆角矩形外沿的有向距离：里头是负的 / 零，外头是正的（同 GPUI 的 quad_sdf_impl）\n" //
            + "float quadSdf(vec2 cornerToPoint, float r) {\n" //
            + "  return length(max(vec2(0.0), cornerToPoint)) + min(0.0, max(cornerToPoint.x, cornerToPoint.y)) - r;\n" //
            + "}\n" //
            + "\n" //
            + "// 盖住了多少：像素的中心正好在边上算一半，往里、往外各半个像素是一道平的渐变\n" //
            + "float cover(float d, float px) {\n" //
            + "  return clamp(0.5 - d / px, 0.0, 1.0);\n" //
            + "}\n" //
            + "\n" //
            + "void main() {\n" //
            + "  vec2 cornerToPoint = abs(v_local) - u_half;\n" //
            + "  float outer = quadSdf(cornerToPoint + u_shape.x, u_shape.x);\n" //
            + "  float px = max(u_pixel.x, u_pixel.y);\n" //
            + "  float fill = cover(outer, px);\n" //
            + "  if (fill <= 0.0) discard;\n" //
            + "  float inner = u_shape.y > 0.0 ? cover(outer + u_shape.y, px) : 1.0;\n"   // 边线里头的部分盖住了多少
            + "  vec4 c = mix(u_border, v_color, inner);\n"                            // 边线上是边线的颜色，再往里是填充色
            + "  vec4 tex = texture2D(u_texture, v_texCoord);\n"                        // 纯白的一张：乘上去不变
            + "  gl_FragColor = vec4(c.rgb * tex.rgb, c.a * fill * tex.a);\n" //
            + "}\n";

    /** 还没问过 / 能用 / 不能用。 */
    private enum State { UNKNOWN, READY, BROKEN }

    private static State state = State.UNKNOWN;
    private static ShaderProgram program;
    /**
     * SpriteBatch 画一块总得给它一张贴图：随手一张 1×1 的白的。片元着色器里取样它一次再乘回去（纯白的，乘了不变）——
     * 这是为了留住 {@code u_texture}：SpriteBatch 每回换上这儿的着色器都会设它，着色器里没有这个名字它就抛异常。
     */
    private static Texture white;
    private static final Color saved = new Color();

    /** 这台机器上能不能用（着色器编得过的）。第一次问的时候才编译；不能用的时候调用的人走老画法。 */
    public static boolean available() {
        if (state == State.UNKNOWN) {
            synchronized (BsQuad.class) {
                if (state == State.UNKNOWN) state = start() ? State.READY : State.BROKEN;
            }
        }
        return state == State.READY;
    }

    private static boolean start() {
        try {
            if (Gdx.gl20 == null) return false;                 // 没有 GL（无头自检）
            ShaderProgram compiled = new ShaderProgram(VERTEX, FRAGMENT);
            if (!compiled.isCompiled()) {
                log.warn("圆角矩形的着色器编不过，控件照旧用老画法（边上有锯齿）：{}", compiled.getLog());
                compiled.dispose();
                return false;
            }
            Pixmap pix = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            pix.drawPixel(0, 0, 0xffffffff);
            Texture texture = new Texture(pix);
            pix.dispose();
            program = compiled;
            white = texture;
            return true;
        } catch (Throwable t) {
            log.warn("圆角矩形的着色器起不来，控件照旧用老画法（边上有锯齿）", t);
            return false;
        }
    }

    /**
     * 画一个圆角矩形：{@code fill} 铺满；{@code border} 不是 null、{@code borderWidth} 大于 0 的时候，外面再描一圈这么粗的边线。
     * 坐标是 batch 现在的坐标（Actor 的 draw 里就是它父容器的那一套），半透明的颜色照常，父容器的不透明度由调用的人乘进颜色里。
     *
     * @param radius 圆角半径，超过短边的一半按一半算
     * @return 画了没有。batch 是 {@link BsQuadBatch} 的时候直接排进它那一批（不切着色器）；是普通的 SpriteBatch 的时候借它画一块；
     *         没有 GL、着色器编不过、batch 是别的种类的时候是 false，调用的人走老画法
     */
    public static boolean roundRect(Batch batch, float x, float y, float width, float height, float radius,
                                    Color fill, Color border, float borderWidth) {
        if (batch instanceof BsQuadBatch quads && quads.shapesReady()) {
            quads.roundRect(x, y, width, height, radius, fill, border, borderWidth);
            return true;
        }
        if (!available() || !(batch instanceof SpriteBatch)) return false;
        try {
            float w = Math.max(1f, width), h = Math.max(1f, height);
            float r = Math.min(Math.max(0f, radius), Math.min(w, h) / 2f);
            boolean outlined = border != null && borderWidth > 0f;
            // 这一块比形状四面各多留一圈：边上那一像素有一半落在形状外头，不给它留地方就画不着
            float pad = 1.5f;
            float qw = w + 2 * pad, qh = h + 2 * pad;
            // 这一块自己的 1 个单位在屏幕上是几个像素：祖先的缩放在变换矩阵里，帧缓冲比窗口大（高分屏）的另乘那个比
            float ratio = (float) Gdx.graphics.getBackBufferWidth() / Gdx.graphics.getWidth();
            Matrix4 t = batch.getTransformMatrix();
            float sx = (float) Math.hypot(t.val[Matrix4.M00], t.val[Matrix4.M10]) * ratio;
            float sy = (float) Math.hypot(t.val[Matrix4.M01], t.val[Matrix4.M11]) * ratio;

            saved.set(batch.getColor());
            batch.setShader(program);                           // 它先把自己攒着的画掉，再绑上这儿的程序、设好 u_projTrans 和 u_texture
            program.setUniformf("u_center", x + w / 2f, y + h / 2f);
            program.setUniformf("u_half", w / 2f, h / 2f);
            program.setUniformf("u_shape", r, outlined ? borderWidth : 0f);
            program.setUniformf("u_pixel", 1f / Math.max(sx, 1e-4f), 1f / Math.max(sy, 1e-4f));
            if (outlined) program.setUniformf("u_border", border.r, border.g, border.b, border.a);
            batch.setColor(fill);
            batch.draw(white, x - pad, y - pad, qw, qh);
            batch.setColor(saved);
            batch.setShader(null);                              // 把这一块画出去，换回它自己的着色器
            return true;
        } catch (Throwable t) {
            // 中途出毛病也一样换回去：不能把这儿的程序留在 batch 上（它后面的字会画成方块）
            try {
                batch.setColor(saved);
                batch.setShader(null);
            } catch (Throwable ignored) {
                // 换不回去也没什么别的能做了
            }
            state = State.BROKEN;
            log.warn("圆角矩形没画出来，以后照旧用老画法（边上有锯齿）", t);
            return false;
        }
    }

    /** 借 SpriteBatch 画一块贴图的时候，四个角的顶点临时放这儿（x、y、颜色、u、v 各一组）。 */
    private static final float[] VERTICES = new float[20];

    /**
     * 一块贴图裁成圆角矩形（{@code radius} 取短边的一半就是正圆）：头像用（2026-12-18）。贴图按"铺满"摆——宽高比和这一块不一样的时候
     * 居中裁掉多出来的，不拉伸。边由片元着色器按离边多远算覆盖度，是一道一屏幕像素宽的渐变，多大的尺寸都不出锯齿。
     *
     * <p>规矩同 {@link #roundRect}：batch 是 {@link BsQuadBatch} 的时候排进它那一批；普通的 SpriteBatch 借这儿的着色器画一块——
     * 片元着色器本来就是"颜色 × 贴图坐标那儿取的样 × 覆盖度"，{@link #roundRect} 画的是一块 1×1 的白，这儿把白换成这块贴图。
     * 贴图坐标可以随便裁（铺满的时候居中裁掉多出来的）：离中心的距离是拿顶点的位置算的，不从贴图坐标来。
     * 坐标是 batch 现在的坐标，{@code (x, y)} 是左下角；{@code tint} 乘在贴图上（null = 不乘），父容器的不透明度由调用的人乘进它里头。</p>
     *
     * @return 画了没有；没有 GL、着色器编不过、batch 是别的种类的时候是 false，调用的人走老画法
     */
    public static boolean roundImage (Batch batch, TextureRegion region, float x, float y, float width, float height, float radius,
                                      @Null Color tint) {
        if (batch instanceof BsQuadBatch quads && quads.shapesReady()) {
            quads.roundImage(region, x, y, width, height, radius, tint);
            return true;
        }
        if (!available() || !(batch instanceof SpriteBatch)) return false;
        try {
            float w = Math.max(1f, width), h = Math.max(1f, height);
            float r = Math.min(Math.max(0f, radius), Math.min(w, h) / 2f);
            // 这一块比形状四面各多留一圈：边上那一像素有一半落在形状外头，不给它留地方就画不着
            float pad = 1.5f;
            // 这一块自己的 1 个单位在屏幕上是几个像素：祖先的缩放在变换矩阵里，帧缓冲比窗口大（高分屏）的另乘那个比
            float ratio = (float) Gdx.graphics.getBackBufferWidth() / Gdx.graphics.getWidth();
            Matrix4 t = batch.getTransformMatrix();
            float sx = (float) Math.hypot(t.val[Matrix4.M00], t.val[Matrix4.M10]) * ratio;
            float sy = (float) Math.hypot(t.val[Matrix4.M01], t.val[Matrix4.M11]) * ratio;

            saved.set(batch.getColor());
            batch.setShader(program);                           // 同 roundRect
            program.setUniformf("u_center", x + w / 2f, y + h / 2f);
            program.setUniformf("u_half", w / 2f, h / 2f);
            program.setUniformf("u_shape", r, 0f);             // 没有边线
            program.setUniformf("u_pixel", 1f / Math.max(sx, 1e-4f), 1f / Math.max(sy, 1e-4f));
            Color color = tint != null ? tint : Color.WHITE;
            batch.setColor(color);
            // 四个角（同 SpriteBatch 的次序：左下、左上、右上、右下），每个角 x、y、颜色、u、v
            float[] uv = BsQuadBatch.coverUv(region, w, h, pad);
            float x1 = x - pad, y1 = y - pad, x2 = x + w + pad, y2 = y + h + pad;
            float c = color.toFloatBits();
            float[] v = VERTICES;
            v[0] = x1; v[1] = y1; v[2] = c; v[3] = uv[0]; v[4] = uv[1];
            v[5] = x1; v[6] = y2; v[7] = c; v[8] = uv[2]; v[9] = uv[3];
            v[10] = x2; v[11] = y2; v[12] = c; v[13] = uv[4]; v[14] = uv[5];
            v[15] = x2; v[16] = y1; v[17] = c; v[18] = uv[6]; v[19] = uv[7];
            batch.draw(region.getTexture(), v, 0, 20);
            batch.setColor(saved);
            batch.setShader(null);                              // 把这一块画出去，换回它自己的着色器
            return true;
        } catch (Throwable t) {
            // 中途出毛病也一样换回去（同 roundRect）
            try {
                batch.setColor(saved);
                batch.setShader(null);
            } catch (Throwable ignored) {
                // 换不回去也没什么别的能做了
            }
            state = State.BROKEN;
            log.warn("裁着画的贴图没画出来，以后照旧用老画法（边上有锯齿）", t);
            return false;
        }
    }
}
