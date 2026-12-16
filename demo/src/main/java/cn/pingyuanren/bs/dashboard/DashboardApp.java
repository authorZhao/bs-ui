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

package cn.pingyuanren.bs.dashboard;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import cn.pingyuanren.bs.game.MySkin;
import cn.pingyuanren.bs.ui.BsAdminTheme;
import cn.pingyuanren.bs.ui.BsDarkTheme;
import cn.pingyuanren.bs.ui.BsLightTheme;
import cn.pingyuanren.bs.ui.BsTheme;
import cn.pingyuanren.bs.ui.BsUI;
import lombok.extern.slf4j.Slf4j;

/**
 * 运维监控大屏入口。
 *
 * <p>皮肤是代码建的（{@link MySkin}，2026-12-16 起同别的演示）：不加载烘焙皮肤，字体从 TTF 按需增量生成，缺省 dark 主题。</p>
 *
 * <p>大数字字体：KPI 的百分比 / 计数要大（64px）。用 {@link MySkin#font} 再要一份 64px 的增量字体，登记成
 * {@code font-big-num} 放进每套皮肤——增量字体用到哪个字才生成哪个，不用管字符集。</p>
 * @author authorZhao
 * @since 2026-07-16
 */
@Slf4j
public class DashboardApp extends Game {

    private static final String SKIN_CP = "cn/pingyuanren/bs/ui/skin";
    private static final String TTF = SKIN_CP + "/LXGWWenKaiScreen.ttf";

    /** KPI 大数字的字号。 */
    private static final int BIG_NUM_SIZE = 64;

    @Override
    public void create() {
        // 1. 三套主题的皮肤（代码建的），切 light
        FileHandle ttf = Gdx.files.internal(TTF);
        BsTheme[] themes = {BsLightTheme.INSTANCE, BsDarkTheme.INSTANCE, BsAdminTheme.INSTANCE};
        for (BsTheme theme : themes) {
            BsUI.registerTheme(theme.name(), theme, MySkin.build(theme, ttf));
        }
        BsUI.setTheme(BsLightTheme.INSTANCE);

        // 2. 大数字字体：所有主题的皮肤共用一份
        for (Skin s : BsUI.registeredSkins()) {
            if (s instanceof MySkin my) my.addFont("font-big-num", MySkin.font(ttf, BIG_NUM_SIZE));
        }

        setScreen(new DashboardScreen());
    }

    @Override
    public void dispose() {
        super.dispose();
        // 先放皮肤、再放字体：皮肤放的时候先把共用的字体（含 font-big-num）从自己身上摘出去，字体留到最后
        for (Skin s : BsUI.registeredSkins()) s.dispose();
        MySkin.disposeFonts();
        BsUI.dispose();
    }
}
