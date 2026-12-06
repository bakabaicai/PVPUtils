package com.pvp_utils.client.util;

import com.pvp_utils.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.List;

/**
 * Appends a clickable {@code [c]} button to chat messages. Clicking it copies the
 * original plain text of that message to the clipboard.
 */
public final class ChatCopyButton {
    public static final String LABEL = "[c]";
    private static final String HOVER_TEXT = "点击复制这条消息 / Click to copy";

    private ChatCopyButton() {
    }

    public static Component decorate(Component message) {
        return decorate(message, Config.chatCopyButton);
    }

    static Component decorate(Component message, boolean enabled) {
        if (message == null || !enabled || isDecorated(message)) {
            return message;
        }
        String plainText = message.getString();
        if (plainText.isEmpty()) {
            return message;
        }
        MutableComponent button = Component.literal(LABEL).withStyle(Style.EMPTY
                .withColor(ChatFormatting.GRAY)
                .withClickEvent(new ClickEvent.CopyToClipboard(plainText))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(HOVER_TEXT))));
        return Component.empty().append(message).append(Component.literal(" ")).append(button);
    }

    private static boolean isDecorated(Component message) {
        List<Component> siblings = message.getSiblings();
        if (siblings.isEmpty()) {
            return false;
        }
        Component last = siblings.getLast();
        return LABEL.equals(last.getString())
                && last.getStyle().getClickEvent() instanceof ClickEvent.CopyToClipboard;
    }
}
