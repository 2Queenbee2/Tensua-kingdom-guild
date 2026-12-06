package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.network.OpenReceptionPayload;
import com.queenbee.kingdomguild.network.ReceptionActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Menu shown when talking to a guild receptionist. */
public class ReceptionScreen extends Screen {
    private static final int W = 220, H = 140;
    private final OpenReceptionPayload data;

    public ReceptionScreen(OpenReceptionPayload data) {
        super(Component.literal("Guild Reception"));
        this.data = data;
    }

    @Override
    protected void init() {
        int x = width / 2 - 90, y = height / 2 - 10;
        if (!data.registered()) {
            addRenderableWidget(Button.builder(Component.literal("Register (" + data.regFee() + ")"), b -> send(ReceptionActionPayload.REGISTER))
                    .bounds(x, y, 180, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.literal("View my Guild Card"), b -> send(ReceptionActionPayload.VIEW_CARD))
                    .bounds(x, y, 180, 20).build());
            Button replace = Button.builder(Component.literal("Replace lost card (" + data.cardFee() + ")"), b -> send(ReceptionActionPayload.REPLACE_CARD))
                    .bounds(x, y + 24, 180, 20).build();
            replace.active = !data.hasCard();
            addRenderableWidget(replace);
        }
        addRenderableWidget(Button.builder(Component.literal("Leave"), b -> onClose()).bounds(x + 50, y + 52, 80, 20).build());
    }

    private void send(int action) {
        PacketDistributor.sendToServer(new ReceptionActionPayload(action));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = width / 2 - W / 2, y = height / 2 - H / 2 - 10;
        super.render(g, mouseX, mouseY, partialTick);
        g.fill(x - 2, y - 2, x + W + 2, y + 52, 0xFFE8C46A);
        g.fill(x, y, x + W, y + 50, 0xFF1B1626);
        g.drawCenteredString(font, data.npcName(), width / 2, y + 8, 0xFFE8C46A);
        String line = data.registered()
                ? "Welcome back to the " + data.guild() + "."
                : "Welcome to the " + data.guild() + ". Want to register?";
        g.drawCenteredString(font, line, width / 2, y + 24, 0xFFFFFFFF);
        if (!data.registered()) g.drawCenteredString(font, "You'll get a soulbound Guild Card.", width / 2, y + 36, 0xFF8F86A6);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
