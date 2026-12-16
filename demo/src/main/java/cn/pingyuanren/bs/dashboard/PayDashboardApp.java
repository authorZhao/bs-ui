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
 * 支付订单分析大屏入口。
 *
 * <p>皮肤是代码建的（{@link MySkin}，2026-12-16 起同别的演示）：不加载烘焙皮肤，字体从 TTF 按需增量生成，缺省 dark 主题。
 * 标题字体是同一份 TTF 的 48px 增量字体，登记成 {@code font-pay-title} 放进每套皮肤——用到哪个字才生成哪个，不用管字符集。</p>
 *
 * @author authorZhao
 * @since 2026-08-13
 */
@Slf4j
public class PayDashboardApp extends Game {

    private static final String SKIN_CP = "cn/pingyuanren/bs/ui/skin";
    private static final String TTF = SKIN_CP + "/LXGWWenKaiScreen.ttf";

    /** 标题的字号。 */
    private static final int TITLE_SIZE = 48;

    @Override
    public void create() {
        FileHandle ttf = Gdx.files.internal(TTF);
        BsTheme[] themes = {BsLightTheme.INSTANCE, BsDarkTheme.INSTANCE, BsAdminTheme.INSTANCE};
        for (BsTheme theme : themes) {
            BsUI.registerTheme(theme.name(), theme, MySkin.build(theme, ttf));
        }
        BsUI.setTheme(BsDarkTheme.INSTANCE);

        for (Skin s : BsUI.registeredSkins()) {
            if (s instanceof MySkin my) my.addFont("font-pay-title", MySkin.font(ttf, TITLE_SIZE));
        }

        setScreen(new PayDashboardScreen());
    }

    @Override
    public void dispose() {
        super.dispose();
        // 先放皮肤、再放字体：皮肤放的时候先把共用的字体（含 font-pay-title）从自己身上摘出去，字体留到最后
        for (Skin s : BsUI.registeredSkins()) s.dispose();
        MySkin.disposeFonts();
        BsUI.dispose();
    }
}
