package com.pvp_utils.client.gui.clickgui.pages;

import com.pvp_utils.Config;
import com.pvp_utils.client.ModuleKeybindManager;
import com.pvp_utils.client.communication.EncryptedChatManager;
import com.pvp_utils.client.gui.clickgui.NewSettingsScreen;
import com.pvp_utils.client.gui.clickgui.UiText;
import com.pvp_utils.client.gui.clickgui.widget.*;

import java.util.List;

public class MiscPage extends BasePage {

    public MiscPage() {
        SettingModule clickGui = new SettingModule(UiText.t("ClickGUI 设置", "ClickGUI Settings"), "", null)
                .standaloneSettingsPage()
                .keybindAction(ModuleKeybindManager.ACTION_CLICK_GUI)
                .addSub(UiText.t("界面样式", "GUI Style"), "",
                        new SettingCycle(List.of(UiText.t("经典", "Classic"), UiText.t("下拉式", "Dropdown")),
                                () -> Config.clickGuiStyle.ordinal(),
                                value -> {
                                    Config.clickGuiStyle = Config.ClickGuiStyle.values()[value];
                                    Config.save();
                                    if (net.minecraft.client.Minecraft.getInstance().screen instanceof NewSettingsScreen screen) screen.applyStyle();
                                 }))
                .addSubVisible(UiText.t("ClickGUI 快捷键", "ClickGUI Keybind"),
                        UiText.t("点击右侧按钮并按下新快捷键", "Click the button and press a new key"),
                        new SettingButton(
                                () -> ModuleKeybindManager.isCapturing(ModuleKeybindManager.ACTION_CLICK_GUI)
                                        ? UiText.t("等待按键…", "Press a key…")
                                        : ModuleKeybindManager.keyName(ModuleKeybindManager.ACTION_CLICK_GUI),
                                () -> ModuleKeybindManager.beginCapture(ModuleKeybindManager.ACTION_CLICK_GUI)),
                        () -> Config.clickGuiStyle == Config.ClickGuiStyle.DROPDOWN)
                .addSub(UiText.t("面板模糊", "Panel Blur"), "",
                        new SettingToggle(Config::isClickGuiPanelBlurEnabled, value -> {
                            if (Config.clickGuiStyle == Config.ClickGuiStyle.DROPDOWN) Config.clickGuiDropdownBlur = value;
                            else Config.clickGuiPanelBlur = value;
                            Config.save();
                        }))
                .addSubChildWhen(Config::isClickGuiPanelBlurEnabled, UiText.t("背景不透明度", "Background Opacity"), "",
                        new SettingSlider(0, 100, "%.0f%%", () -> (double) Config.clickGuiAppearance.backgroundOpacity * 100,
                                value -> { Config.clickGuiAppearance.backgroundOpacity = value.floatValue() / 100f; Config.save(); }))
                .addSub(UiText.t("滚动灵敏度", "Scroll Sensitivity"), "",
                        new SettingSlider(0.2, 5.0, "%.1fx", () -> (double) Config.clickGuiScrollSpeed,
                                value -> { Config.clickGuiScrollSpeed = value.floatValue(); Config.save(); }));
        HudAppearanceSettings.shadow(clickGui, () -> Config.clickGuiAppearance, () -> true);
        modules.add(ModuleBindingIds.preserve(MiscPage.class, 0, clickGui));

        modules.add(ModuleBindingIds.preserve(MiscPage.class, 1, new SettingModule(UiText.t("主界面", "Main Menu"), "", null)
                .addSub(UiText.t("限制帧率", "Frame Limit"), "",
                        new SettingToggle(() -> Config.mainUIFrameLimitEnabled, value -> { Config.mainUIFrameLimitEnabled = value; Config.save(); }))
                .addSubWhen(() -> Config.mainUIFrameLimitEnabled, UiText.t("最大帧率", "Maximum FPS"), "",
                        new SettingSlider(30, 240, "%.0f", () -> (double) Config.mainUIFrameLimit,
                                value -> { Config.mainUIFrameLimit = value.intValue(); Config.save(); }))));

        modules.add(new ClientSettingsModule());

        modules.add(ModuleBindingIds.preserve(MiscPage.class, 3, new SettingModule(UiText.t("语言切换", "Language Switch"), UiText.t("切换界面显示语言", "Switch the interface display language"), null)
                .addSub(UiText.t("语言", "Language"), UiText.t("选择语言，关闭并重新打开界面后生效", "Choose language, close and reopen the UI to apply changes"),
                        new SettingCycle(List.of(UiText.t("中文", "Chinese"), UiText.t("英文", "English")),
                                () -> Config.isChinese ? 0 : 1,
                                i -> { Config.isChinese = i == 0; Config.save(); }))));

        if (Config.restrictedFeaturesUnlocked()) {
            modules.add(ModuleBindingIds.preserve(MiscPage.class, 5, new SettingModule(UiText.t("完整性设置", "Integrity Settings"), UiText.t("选择客户端功能范围", "Select the available client features"), null)
                    .addSub(UiText.t("完整性切换", "Integrity Switch"), UiText.t("同意使用说明后可切换完整模式", "Full mode is available after accepting the usage notice"),
                            new SettingCycle(List.of(UiText.t("受限模式", "Restricted Mode"), UiText.t("完整模式", "Full Mode")),
                                    () -> Config.fullMode ? 1 : 0,
                                    i -> { Config.termsRead = true; Config.fullMode = i == 1; Config.save(); }))));
        }

        SettingModule fakeFpsModule = new SettingModule(UiText.t("假帧率", "Fake FPS"), UiText.t("伪装运行时帧数", "Spoof the runtime frame rate"),
                new SettingToggle(() -> Config.fakeFps, v -> { Config.fakeFps = v; Config.save(); }))
                .addSub(UiText.t("最小帧数", "Minimum FPS"), UiText.t("关闭随机跳变时固定使用此值", "Used as a fixed value when random jumps are disabled"),
                        new SettingSlider(1, 99999, "%.0f", () -> (double) Config.fakeFpsMin,
                                v -> { Config.fakeFpsMin = Math.min(Config.fakeFpsMax, Config.clampFakeFps((int) Math.round(v))); Config.save(); }))
                .addSub(UiText.t("最大帧数", "Maximum FPS"), "",
                        new SettingSlider(1, 99999, "%.0f", () -> (double) Config.fakeFpsMax,
                                v -> { Config.fakeFpsMax = Math.max(Config.fakeFpsMin, Config.clampFakeFps((int) Math.round(v))); Config.save(); }))
                .addSub(UiText.t("随机帧数跳变", "Random FPS Jumps"), UiText.t("按随机间隔在帧数区间内切换", "Change FPS within the range at random intervals"),
                        new SettingToggle(() -> Config.fakeFpsRandom, v -> { Config.fakeFpsRandom = v; Config.save(); }))
                .addSub(UiText.t("最小跳变时长", "Minimum Jump Interval"), "",
                        new SettingSlider(0.1, 3.0, "%.1fs", () -> (double) Config.fakeFpsJumpMinSeconds,
                                v -> { Config.fakeFpsJumpMinSeconds = Math.min(Config.fakeFpsJumpMaxSeconds, Config.clampFakeFpsJumpSeconds(v.floatValue())); Config.save(); }),
                        () -> Config.fakeFpsRandom)
                .addSub(UiText.t("最大跳变时长", "Maximum Jump Interval"), "",
                        new SettingSlider(0.1, 3.0, "%.1fs", () -> (double) Config.fakeFpsJumpMaxSeconds,
                                v -> { Config.fakeFpsJumpMaxSeconds = Math.max(Config.fakeFpsJumpMinSeconds, Config.clampFakeFpsJumpSeconds(v.floatValue())); Config.save(); }),
                        () -> Config.fakeFpsRandom);
        fakeFpsModule.setBindingId(getClass().getName() + ".fake_fps");
        modules.add(ModuleBindingIds.preserve(MiscPage.class, 5 + (Config.restrictedFeaturesUnlocked() ? 1 : 0), fakeFpsModule));

        SettingModule encryptedChat = new SettingModule(UiText.t("客户端加密聊天", "Client Encrypted Chat"),
                UiText.t("使用算法加密聊天，仅有同客户端且密钥一致的用户才可见你发送的文本",
                        "Encrypt chat messages so only users of this client with the same key can read your text"),
                null)
                .addSub(UiText.t("密钥", "Key"), UiText.t("至少5个字符", "At least 5 characters"), new SettingEncryptionKey())
                .addSubVisible(UiText.t("密钥状态", "Key Status"), "",
                        new SettingLabel(() -> UiText.t("配置至少5个字符的密钥后生效", "Set a key with at least 5 characters to activate encryption"), 274f),
                        () -> !EncryptedChatManager.hasValidKey())
                .addSub(UiText.t("加密普通聊天内容", "Encrypt Public Chat"), "",
                        new SettingToggle(() -> Config.encryptPublicChat, value -> { Config.encryptPublicChat = value; Config.save(); }))
                .addSub(UiText.t("加密私聊聊天内容", "Encrypt Private Chat"), "",
                        new SettingToggle(() -> Config.encryptPrivateChat, value -> { Config.encryptPrivateChat = value; Config.save(); }))
                .addSub(UiText.t("公共加密聊天", "Public Encrypted Chat"), UiText.t("使用 /pc 发送，所有 PVPUtils 用户可见", "Send with /pc; visible to every PVPUtils user"),
                        new SettingToggle(() -> Config.publicChat, value -> { Config.publicChat = value; Config.save(); }));
        encryptedChat.setBindingId(getClass().getName() + ".encrypted_chat");
        modules.add(encryptedChat);

        SettingModule resourcePackGuard = new SettingModule(UiText.t("服务器资源包防护", "Server Resource Pack Guard"),
                UiText.t("服务器推送资源包时强制弹窗确认，避免自动加载恶意字体",
                        "Always prompt before loading server resource packs to avoid malicious fonts"),
                new SettingToggle(() -> Config.blockServerResourcePacks, value -> { Config.blockServerResourcePacks = value; Config.save(); }));
        resourcePackGuard.setBindingId(getClass().getName() + ".resource_pack_guard");
        modules.add(resourcePackGuard);
    }

    @Override public String getTitle() { return UiText.t("其他设置", "Misc Settings"); }
    @Override public String getSubtitle() { return UiText.t("其他杂项功能", "Other miscellaneous features"); }
}
