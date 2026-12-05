package com.pvp_utils.mixin.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Gui.class)
public interface WorldTransitionGuiInvoker {
    @Invoker("renderTitle")
    void pvp_utils$renderTransitionTitle(GuiGraphics graphics, DeltaTracker deltaTracker);
}
