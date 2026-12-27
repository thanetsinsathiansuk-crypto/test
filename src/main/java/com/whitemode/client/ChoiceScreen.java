package com.whitemode.client;

import com.whitemode.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Random;

public class ChoiceScreen extends Screen {
    private final Random random = new Random();
    private int yesTicks = -1, noTicks = -1;

    public ChoiceScreen() { super(Component.empty()); }

    @Override
    protected void init() {
        if (yesTicks < 0 && noTicks < 0) {
            addRenderableWidget(Button.builder(Component.literal("Yes"), b -> {
                yesTicks = 0;
                clearWidgets();
            }).bounds(width / 2 - 60, height / 2, 120, 20).build());
        }
    }

    private int noY() { return height / 2 + 36; }

    @Override
    public void tick() {
        if (yesTicks >= 0 && ++yesTicks >= 60) {
            ClientState.local().offer = false;
            PacketDistributor.sendToServer(new Net.Input(Net.DECLINE_WHITE));
            minecraft.setScreen(new DeathScreen(null, minecraft.level.getLevelData().isHardcore()));
        }
        if (noTicks >= 0) {
            noTicks++;
            if (noTicks == 45) {
                ClientState.local().offer = false;
                Shatter.begin();
                PacketDistributor.sendToServer(new Net.Input(Net.ACCEPT_WHITE));
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, width, height, 0xFF000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        if (yesTicks >= 0) return;
        if (noTicks >= 0) {
            Shatter.drawCracks(g, width, height, Math.min(1f, (noTicks + partial) / 40f));
            return;
        }
        g.drawCenteredString(font, "Are you ready to disappear forever?", width / 2, height / 2 - 40, 0xFFFFFF);
        // "No": no button frame, shaking and glitching, letter by letter
        boolean glitch = random.nextInt(12) == 0;
        int x = width / 2 - font.width("No") / 2;
        for (char c : "No".toCharArray()) {
            String ch = String.valueOf(c);
            int dx = random.nextInt(3) - 1 + (glitch ? random.nextInt(9) - 4 : 0);
            int dy = random.nextInt(3) - 1;
            if (glitch) {
                g.drawString(font, ch, x + dx - 2, noY() + dy, 0x80FF3030, false);
                g.drawString(font, ch, x + dx + 2, noY() + dy, 0x8030FFFF, false);
            }
            g.drawString(font, ch, x + dx, noY() + dy, 0xFFFFFF, false);
            x += font.width(ch);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && yesTicks < 0 && noTicks < 0
                && Math.abs(mouseX - width / 2.0) < 16 && Math.abs(mouseY - (noY() + 4)) < 10) {
            noTicks = 0;
            clearWidgets();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }
}
