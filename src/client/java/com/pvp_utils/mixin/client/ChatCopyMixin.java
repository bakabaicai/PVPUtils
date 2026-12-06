package com.pvp_utils.mixin.client;

import com.pvp_utils.client.util.ChatCopyButton;
import net.minecraft.client.GuiMessage;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GuiMessage.class)
public class ChatCopyMixin {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, index = 2)
    private Component pvp_utils$appendCopyButton(Component content) {
        return ChatCopyButton.decorate(content);
    }
}
