package com.whitemode.client;

import com.whitemode.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

public class DimensionScreen extends Screen {
    public DimensionScreen() { super(Component.literal("Choose Dimension")); }

    @Override
    protected void init() {
        String[] names = {"Overworld", "Nether", "The End"};
        for (int i = 0; i < 3; i++) {
            int code = Net.DIM_OVERWORLD + i;
            addRenderableWidget(Button.builder(Component.literal(names[i]), b -> {
                PacketDistributor.sendToServer(new Net.Input(code));
                onClose();
            }).bounds(width / 2 - 75, height / 2 - 30 + i * 24, 150, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        g.drawCenteredString(font, title, width / 2, height / 2 - 50, 0xFFFFFF);
    }

    @Override public boolean isPauseScreen() { return false; }
}
