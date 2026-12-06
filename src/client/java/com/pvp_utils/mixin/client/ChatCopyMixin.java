package com.pvp_utils.mixin.client;

import com.pvp_utils.client.util.ChatCopyButton;
import net.minecraft.client.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(GuiMessage.class)
public class ChatCopyMixin {
    @ModifyArg(method = "splitLines", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ComponentRenderUtils;wrapComponents(Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/client/gui/Font;)Ljava/util/List;"), index = 0)
    private FormattedText pvp_utils$appendCopyButton(FormattedText content) {
        return content instanceof Component component
                ? ChatCopyButton.decorate(component) : content;
    }
}
