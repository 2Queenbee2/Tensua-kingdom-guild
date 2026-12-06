package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.network.OpenReceptionPayload;
import com.queenbee.kingdomguild.network.ReceptionActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Menu shown when talking to a guild's receptionist. */
public class ReceptionScreen extends Screen {
    private static final int W = 230;
    private final OpenReceptionPayload d;

    public ReceptionScreen(OpenReceptionPayload d) {
        super(Component.literal("Guild Reception"));
        this.d = d;
    }

    @Override
    protected void init() {
        int x = width / 2 - 90, y = height / 2 - 14;
        if (!d.isMember()) {
            String label = d.licensed() ? "Join " + d.guild() : "Join and get a license (" + d.regFee() + ")";
            Button join = Button.builder(Component.literal(label), b -> send(ReceptionActionPayload.JOIN)).bounds(x, y, 180, 20).build();
            join.active = d.members() < d.maxMembers();
            addRenderableWidget(join);
            y += 24;
        } else if (!d.isMain()) {
            addRenderableWidget(Button.builder(Component.literal("Make this my main guild"), b -> send(ReceptionActionPayload.SET_MAIN)).bounds(x, y, 180, 20).build());
            y += 24;
        }
        if (d.licensed()) {
            addRenderableWidget(Button.builder(Component.literal("View my Guild Card"), b -> send(ReceptionActionPayload.VIEW_CARD)).bounds(x, y, 180, 20).build());
            y += 24;
            if (!d.hasCard()) {
                addRenderableWidget(Button.builder(Component.literal("Replace lost card (" + d.cardFee() + ")"), b -> send(ReceptionActionPayload.REPLACE_CARD)).bounds(x, y, 180, 20).build());
                y += 24;
            }
        }
        if (d.isMember() && !d.isMaster()) {
            addRenderableWidget(Button.builder(Component.literal("Leave " + d.guild()), b -> send(ReceptionActionPayload.LEAVE)).bounds(x, y, 180, 20).build());
            y += 24;
        }
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(x + 50, y + 4, 80, 20).build());
    }

    private void send(int action) {
        PacketDistributor.sendToServer(new ReceptionActionPayload(d.guildId(), action));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = width / 2 - W / 2, y = height / 2 - 76;
        g.fill(x - 2, y - 2, x + W + 2, y + 58, 0xFFD6AF60);
        g.fill(x, y, x + W, y + 56, 0xFF1C2742);
        g.drawCenteredString(font, d.guild(), width / 2, y + 7, 0xFFF2E3BE);
        g.drawCenteredString(font, "Guild level " + d.level() + "  -  " + d.members() + " / " + d.maxMembers() + " members", width / 2, y + 20, 0xFFB9C3DA);
        String line;
        if (d.isMember()) line = d.npcName() + ": Welcome back.";
        else if (d.members() >= d.maxMembers()) line = d.npcName() + ": Sorry, we're full right now.";
        else line = d.npcName() + ": Looking to join us?";
        g.drawCenteredString(font, line, width / 2, y + 38, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
