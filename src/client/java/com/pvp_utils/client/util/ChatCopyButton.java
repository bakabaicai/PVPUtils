package com.pvp_utils.client.util;

import com.pvp_utils.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;

public final class ChatCopyButton {
    private ChatCopyButton() {
    }

    public static Component decorate(Component message) {
        if (message == null || !Config.chatCopyButton || isDecorated(message)) return message;
        String text = message.getString();
        if (text.isEmpty()) return message;
        Component button = Component.literal("[c]").withStyle(Style.EMPTY
                .withColor(ChatFormatting.GRAY)
                .withClickEvent(new ClickEvent.CopyToClipboard(text))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("点击复制"))));
        return Component.empty().append(message).append(Component.literal(" ")).append(button);
    }

    private static boolean isDecorated(Component message) {
        var siblings = message.getSiblings();
        if (siblings.isEmpty()) return false;
        Component last = siblings.getLast();
        return "[c]".equals(last.getString())
                && last.getStyle().getClickEvent() instanceof ClickEvent.CopyToClipboard;
    }
}
