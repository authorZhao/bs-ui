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
package cn.pingyuanren.bs.test;

import cn.pingyuanren.bs.common.PlatformStatic;
import cn.pingyuanren.bs.common.impl.DeskPlatform;
import cn.pingyuanren.bs.game.CodeSkinDemoApp;
import cn.pingyuanren.bs.ui.BsFonts;
import cn.pingyuanren.bs.ui.BsUI;
import cn.pingyuanren.bs.ui.font.BsGlyphRasterizer;
import cn.pingyuanren.bs.ui.font.BsRasterFontData;
import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.BitmapFont.Glyph;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;

/**
 * 「不给字体」的桌面入口（2026-12-16）：登记 {@link AwtGlyphRasterizer}，演示应用（{@link CodeSkinDemoApp}）照常
 * {@code BsCodeSkin.build(主题)}——字由系统字体出，不读字体文件、不走 FreeType。网页上同一个应用换成浏览器字体
 * （{@code ./gradlew :teavm:buildWebFont -Pdemo=codeskin}），应用代码一行不用改。
 *
 * <p>用法（IDEA 里右键 Run；或命令行）：
 * {@code ./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher}</p>
 *
 * <p><b>无界面自检</b>（看不见窗口、跑完自己退，验证"光栅字体"这条路：字形画出来了、进了贴图页、画到屏上有墨）：
 * {@code ./gradlew :lwjgl3:run -PmainClass=cn.pingyuanren.bs.test.AwtFontLauncher -PrasterProbe=4}
 * （这个参数让 run 任务给应用带上 {@code bs.hidden} / {@code bs.autoExit}）。输出里找 {@code [raster] 结果：对}。</p>
 *
 * @author authorZhao
 * @since 2026-12-16
 */
public final class AwtFontLauncher {

    public static void main(String[] args) {
        boolean hidden = Boolean.getBoolean("bs.hidden");
        int autoExitSeconds = Integer.getInteger("bs.autoExit", 0);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("bs-ui：不给字体（系统字体）");
        config.setWindowedMode(720, 520);
        config.useVsync(true);
        config.setSamples(4);
        if (hidden) config.setInitialVisible(false);
        PlatformStatic.registerImpl(DeskPlatform.class);
        // 平台的光栅器：登记了以后 BsCodeSkin.build(主题) 不给字体，用的就是它
        BsFonts.setPlatformRasterizer(new AwtGlyphRasterizer());
        CodeSkinDemoApp app = new CodeSkinDemoApp();
        if (hidden && autoExitSeconds > 0) {
            new Lwjgl3Application(new RasterProbe(app, autoExitSeconds), config);
        } else {
            new Lwjgl3Application(app, config);
        }
    }

    /**
     * 藏着窗口跑几秒、核一遍光栅字体再退出（见类注释）。核三样：皮肤里的字体是 {@link BsRasterFontData}；
     * "中"和"A"的字形画出来了、尺寸说得过去；拿这份字体往屏幕上画一串字，读回来的像素里有墨。
     */
    static final class RasterProbe implements ApplicationListener {
        private final CodeSkinDemoApp app;
        private final int exitAfterSeconds;
        private int frames;
        private boolean checked;
        private long checkedAt;

        RasterProbe(CodeSkinDemoApp app, int exitAfterSeconds) {
            this.app = app;
            this.exitAfterSeconds = exitAfterSeconds;
        }

        @Override
        public void create() {
            app.create();
        }

        @Override
        public void resize(int width, int height) {
            app.resize(width, height);
        }

        @Override
        public void render() {
            app.render();
            // 等界面画稳（第 6 帧起核一回）：这时候标题、表单上的字都已经画到过，字形该生成的都生成了
            if (!checked && ++frames >= 6) {
                checked = true;
                checkedAt = System.currentTimeMillis();
                check();
            }
            // 核完再留几秒（看一眼 dispose 那一路走不走得通）就退。按时间不按帧数：藏着窗口的时候帧率很低
            if (checked && System.currentTimeMillis() - checkedAt >= exitAfterSeconds * 1000L) {
                Gdx.app.exit();
            }
        }

        private void check() {
            String problem = null;
            String detail = "";
            try {
                BitmapFont font = BsUI.getSkin().get("default", BitmapFont.class);
                String source = BsFonts.platformFonts().name();
                boolean raster = font.getData() instanceof BsRasterFontData;
                Glyph zh = font.getData().getGlyph('中');
                Glyph en = font.getData().getGlyph('A');
                detail = "来源=" + source + "; data=" + font.getData().getClass().getSimpleName()
                        + "; 中=" + zh.width + "x" + zh.height + "; A=" + en.width + "x" + en.height
                        + "; capHeight=" + Math.round(font.getData().capHeight)
                        + "; lineHeight=" + Math.round(font.getData().lineHeight)
                        + "; ascent=" + Math.round(font.getData().ascent)
                        + "; 度量=" + (font.getData() instanceof BsRasterFontData r ? String.valueOf(r.rasterizer().metrics(18)) : "-")
                        + "; 行=" + (BsFonts.platformRasterizer() instanceof AwtGlyphRasterizer awt ? awt.debugMetrics(18) : "-");
                if (!raster) {
                    problem = "皮肤里的字体不是 BsRasterFontData";
                } else if (zh.width < 8 || zh.height < 12 || en.width < 5 || en.height < 8) {
                    problem = "字形尺寸不对（没画出来）";
                } else if (font.getData().lineHeight < zh.height) {
                    problem = "行高比汉字还矮（多行的字会叠在一起）";
                } else {
                    int[] ink = inkOnScreen(font, "中A文b");
                    detail += "; 墨=" + ink[0];
                    if (ink[0] < 150) {
                        problem = "画到屏上没墨（贴图没传上去，或者画错了地方）";
                    } else {
                        // 位置：libGDX 的规矩是画字的 y 在大写字母的顶上（addText 里加的 data.ascent，FreeType 字体的 yoffset 里
                        // 又减回字体顶到基线那一截），所以基线 = y − capHeight。拿光栅器自己画的"中"折算出墨该在哪几行，
                        // 同真画出来的比，差不过 1 行——yoffset 的公式错了（漏减、正负号反）这儿就红了
                        BsRasterFontData data = (BsRasterFontData) font.getData();
                        int baseline = Math.round(DRAW_Y - data.capHeight);
                        int[] expect = inkRowsOf(data.rasterizer().rasterize('中', data.px()), baseline);
                        int[] one = inkOnScreen(font, "中");
                        detail += "; 基线=" + baseline + "; \"中\"的行=" + one[1] + ".." + one[2]
                                + "（照光栅器的像素框该是 " + expect[0] + ".." + expect[1] + "）";
                        if (Math.abs(one[1] - expect[0]) > 1 || Math.abs(one[2] - expect[1]) > 1) {
                            problem = "字画的位置不对（基线算错了：yoffset 的公式）";
                        }
                    }
                }
            } catch (Throwable t) {
                problem = "异常 " + t;
                t.printStackTrace(System.out);   // 这个模块没挂 slf4j 的实现，log 不出东西：自检的结果直接打印
            }
            if (problem == null) {
                System.out.println("[raster] " + detail + "；结果：对");
            } else {
                System.out.println("[raster] " + detail + "；结果：不对——" + problem);
            }
        }

        /** 画字的位置（屏幕坐标，y 往上）：行的顶。 */
        private static final int DRAW_X = 40;
        private static final int DRAW_Y = 120;

        /**
         * 光栅器画的一个字形，真放到屏幕上以后墨该在哪几行（行号从屏幕底上数）：{@code top} 是位图顶到基线的距离，
         * 位图里头一个、末一个有墨的行折到基线坐标上。放完把位图放掉。
         */
        private static int[] inkRowsOf(BsGlyphRasterizer.Raster raster, int baseline) {
            Pixmap pixmap = raster.pixmap();
            int first = -1, last = -1;
            for (int y = 0; y < pixmap.getHeight(); y++) {
                for (int x = 0; x < pixmap.getWidth(); x++) {
                    int a = pixmap.getPixel(x, y) & 0xff;
                    if (a > 100) {                     // 同下面数墨的门槛（白字压在黑底上：三通道加起来过 300）
                        if (first < 0) first = y;
                        last = y;
                        break;
                    }
                }
            }
            pixmap.dispose();
            return new int[]{baseline + raster.top() - last, baseline + raster.top() - first};
        }

        /**
         * 清成黑的，拿这份字体画一串字，读回像素：{亮点的个数, 最矮的一行, 最高的一行}（行号从屏幕底上数）。
         */
        private int[] inkOnScreen(BitmapFont font, String text) {
            Graphics g = Gdx.graphics;
            int w = g.getWidth(), h = g.getHeight();
            Gdx.gl.glClearColor(0, 0, 0, 1);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            SpriteBatch batch = new SpriteBatch();
            batch.getProjectionMatrix().setToOrtho2D(0, 0, w, h);
            batch.begin();
            font.setColor(Color.WHITE);
            font.draw(batch, text, DRAW_X, DRAW_Y);
            batch.end();
            batch.dispose();
            Pixmap screen = Pixmap.createFromFrameBuffer(0, 0, w, h);
            int ink = 0, low = -1, high = -1;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = screen.getPixel(x, y);
                    int r = (p & 0xff000000) >>> 24, gr = (p & 0x00ff0000) >>> 16, b = (p & 0x0000ff00) >>> 8;
                    if (r + gr + b > 300) {
                        ink++;
                        if (low < 0) low = y;
                        high = y;
                    }
                }
            }
            screen.dispose();
            return new int[]{ink, low, high};
        }

        @Override
        public void pause() {
            app.pause();
        }

        @Override
        public void resume() {
            app.resume();
        }

        @Override
        public void dispose() {
            app.dispose();
        }
    }
}
