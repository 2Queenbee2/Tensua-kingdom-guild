package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.network.OpenReceptionPayload;
import com.queenbee.kingdomguild.network.ReceptionActionPayload;
import com.queenbee.kingdomguild.network.RegisterPartyPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Menu shown when talking to a guild's receptionist: guild membership on the left, bounties and party on the right. */
public class ReceptionScreen extends Screen {
    private static final int W = 330, COL = 150;
    private final OpenReceptionPayload d;
    private EditBox partyName;
    private boolean typingParty;

    public ReceptionScreen(OpenReceptionPayload d) {
        super(Component.literal("Guild Reception"));
        this.d = d;
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = width / 2 - COL - 6, right = width / 2 + 6, y0 = height / 2 - 30;

        if (typingParty) {
            partyName = new EditBox(font, width / 2 - 90, y0, 180, 20, Component.literal("Party name"));
            partyName.setMaxLength(16);
            partyName.setHint(Component.literal("Your party's exact name"));
            addRenderableWidget(partyName);
            setInitialFocus(partyName);
            addRenderableWidget(Button.builder(Component.literal("Register"), b -> {
                PacketDistributor.sendToServer(new RegisterPartyPayload(d.guildId(), partyName.getValue()));
                onClose();
            }).bounds(width / 2 - 90, y0 + 26, 86, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Back"), b -> { typingParty = false; init(); }).bounds(width / 2 + 4, y0 + 26, 86, 20).build());
            return;
        }

        // ---- guild column ----
        int y = y0;
        if (!d.isMember()) {
            String label = d.licensed() ? "Join " + d.guild() : "Join + license (" + d.regFee() + ")";
            Button join = Button.builder(Component.literal(label), b -> send(ReceptionActionPayload.JOIN)).bounds(left, y, COL, 20).build();
            join.active = d.members() < d.maxMembers();
            addRenderableWidget(join);
            y += 24;
        } else if (!d.isMain()) {
            addRenderableWidget(Button.builder(Component.literal("Make main guild"), b -> send(ReceptionActionPayload.SET_MAIN)).bounds(left, y, COL, 20).build());
            y += 24;
        }
        if (d.licensed()) {
            addRenderableWidget(Button.builder(Component.literal("View my Guild Card"), b -> send(ReceptionActionPayload.VIEW_CARD)).bounds(left, y, COL, 20).build());
            y += 24;
            addRenderableWidget(Button.builder(Component.literal("New card (" + d.cardFee() + ")"), b -> send(ReceptionActionPayload.REPLACE_CARD)).bounds(left, y, COL, 20).build());
            y += 24;
        }
        if (d.isMember() && !d.isMaster()) {
            addRenderableWidget(Button.builder(Component.literal("Leave " + d.guild()), b -> send(ReceptionActionPayload.LEAVE)).bounds(left, y, COL, 20).build());
            y += 24;
        }
        if (!d.trial().isEmpty()) {
            addRenderableWidget(Button.builder(Component.literal(d.trial()), b -> send(ReceptionActionPayload.OPEN_TRIAL)).bounds(left, y, COL, 20).build());
        }

        // ---- bounty + party column ----
        y = y0;
        if (d.licensed()) {
            Button accept = Button.builder(Component.literal("Accept bounty"), b -> send(ReceptionActionPayload.ACCEPT)).bounds(right, y, COL, 20).build();
            accept.active = d.canAccept();
            addRenderableWidget(accept);
            y += 24;
            Button submit = Button.builder(Component.literal("Hand in bounty"), b -> send(ReceptionActionPayload.SUBMIT)).bounds(right, y, COL, 20).build();
            submit.active = d.canSubmit() || d.hasActive();
            addRenderableWidget(submit);
            y += 24;
            if (d.hasActive() || d.canSubmit()) {
                addRenderableWidget(Button.builder(Component.literal("Give up bounty"), b -> send(ReceptionActionPayload.ABANDON)).bounds(right, y, COL, 20).build());
                y += 24;
            }
            addRenderableWidget(Button.builder(Component.literal(d.deliveries() > 0 ? "Bounty chest (" + d.deliveries() + ")" : "Bounty chest"), b -> send(ReceptionActionPayload.COLLECT)).bounds(right, y, COL, 20).build());
            y += 24;
            if (d.inParty() && d.partyLeader()) {
                if (!d.partyRegisteredHere()) {
                    addRenderableWidget(Button.builder(Component.literal("Register party"), b -> { typingParty = true; init(); }).bounds(right, y, COL, 20).build());
                    y += 24;
                }
                addRenderableWidget(Button.builder(Component.literal("Disband party"), b -> send(ReceptionActionPayload.PARTY_DISBAND)).bounds(right, y, COL, 20).build());
            }
        }

        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(width / 2 - 40, height / 2 + 108, 80, 20).build());
    }

    private void send(int action) {
        TrialScreen.lastGuild = d.guildId();
        PacketDistributor.sendToServer(new ReceptionActionPayload(d.guildId(), action));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = width / 2 - W / 2, y = height / 2 - 96;
        g.fill(x - 2, y - 2, x + W + 2, y + 58, 0xFFD6AF60);
        g.fill(x, y, x + W, y + 56, 0xFF1C2742);
        g.drawCenteredString(font, d.guild(), width / 2, y + 7, 0xFFF2E3BE);
        g.drawCenteredString(font, "Guild level " + d.level() + "  -  " + d.members() + " / " + d.maxMembers() + " members", width / 2, y + 20, 0xFFB9C3DA);
        String line;
        if (typingParty) line = d.npcName() + ": What's your party called?";
        else if (d.canSubmit()) line = d.npcName() + ": Oh, you've finished a bounty!";
        else if (d.canAccept()) line = d.npcName() + ": Here to accept a bounty?";
        else if (d.isMember()) line = d.npcName() + ": Welcome back.";
        else if (d.members() >= d.maxMembers()) line = d.npcName() + ": Sorry, we're full right now.";
        else line = d.npcName() + ": Looking to join us?";
        g.drawCenteredString(font, line, width / 2, y + 38, 0xFFFFFFFF);
        if (!typingParty && d.licensed()) {
            g.drawCenteredString(font, "Guild", width / 2 - COL / 2 - 6, height / 2 - 42, 0xFFD6AF60);
            g.drawCenteredString(font, "Bounties & Party", width / 2 + COL / 2 + 6, height / 2 - 42, 0xFFD6AF60);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
