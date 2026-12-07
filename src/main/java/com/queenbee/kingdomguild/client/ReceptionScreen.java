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
    private static final int W = 372, COL = 166;
    private final OpenReceptionPayload d;
    private EditBox partyName;
    private boolean typingParty;

    public ReceptionScreen(OpenReceptionPayload d) {
        super(Component.literal("Guild Reception"));
        this.d = d;
    }

    private int rows = 1, top;
    private static final int GOLD = 0xFFD6AF60, CREAM = 0xFFF2E3BE, NAVY = 0xFF1C2742, INK = 0xFF2A1A0E, PAPER = 0xFFEADBB6, PAPER_DARK = 0xFFD9C79C;

    private int panelH() { return typingParty ? 132 : 94 + rows * 24 + 34; }

    @Override
    protected void init() {
        clearWidgets();
        java.util.List<Button> leftCol = new java.util.ArrayList<>(), rightCol = new java.util.ArrayList<>();

        if (typingParty) {
            top = height / 2 - panelH() / 2;
            int y0 = top + 66;
            partyName = new EditBox(font, width / 2 - 90, y0, 180, 20, Component.literal("Party name"));
            partyName.setMaxLength(16);
            partyName.setHint(Component.literal("Your party's exact name"));
            addRenderableWidget(partyName);
            setInitialFocus(partyName);
            addRenderableWidget(Button.builder(Component.literal("Register"), b -> {
                PacketDistributor.sendToServer(new RegisterPartyPayload(d.guildId(), partyName.getValue()));
                onClose();
            }).bounds(width / 2 - 90, y0 + 28, 86, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Back"), b -> { typingParty = false; init(); }).bounds(width / 2 + 4, y0 + 28, 86, 20).build());
            return;
        }

        // ---- guild column ----
        if (!d.isMember()) {
            boolean transfer = !d.currentGuild().isEmpty();
            Button join = Button.builder(Component.literal(transfer ? "Transfer to this guild" : "Join the guild"), b -> {
                TrialScreen.lastGuild = d.guildId();
                minecraft.setScreen(new JoinScreen(d));
            }).size(COL, 20).build();
            join.active = d.members() < d.maxMembers();
            if (!d.joinBlock().isEmpty()) {
                join.active = false;
                join.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(d.joinBlock())));
            }
            leftCol.add(join);
        } else if (!d.isMain()) leftCol.add(btn("Make main guild", ReceptionActionPayload.SET_MAIN));
        if (d.licensed()) {
            leftCol.add(btn("View my Guild Card", ReceptionActionPayload.VIEW_CARD));
            leftCol.add(btn("New card (" + d.cardFee() + ")", ReceptionActionPayload.REPLACE_CARD));
        }
        if (d.isMember() && !d.isMaster()) leftCol.add(btn("Leave " + d.guild(), ReceptionActionPayload.LEAVE));
        if (!d.trial().isEmpty()) leftCol.add(btn("\u2694 " + d.trial(), ReceptionActionPayload.OPEN_TRIAL));
        if (!d.dues().isEmpty()) leftCol.add(0, btn(d.dues(), ReceptionActionPayload.PAY_DUES));

        // ---- bounty + party column ----
        if (d.licensed()) {
            Button accept = btn("Accept bounty", ReceptionActionPayload.ACCEPT);
            accept.active = d.canAccept();
            rightCol.add(accept);
            Button submit = btn("Hand in bounty", ReceptionActionPayload.SUBMIT);
            submit.active = d.canSubmit() || d.hasActive();
            rightCol.add(submit);
            if (d.hasActive() || d.canSubmit()) rightCol.add(btn("Give up bounty", ReceptionActionPayload.ABANDON));
            rightCol.add(btn(d.deliveries() > 0 ? "Bounty chest (" + d.deliveries() + ")" : "Bounty chest", ReceptionActionPayload.COLLECT));
            if (d.inParty() && d.partyLeader()) {
                if (!d.partyRegisteredHere())
                    rightCol.add(Button.builder(Component.literal("Register party"), b -> { typingParty = true; init(); }).size(COL, 20).build());
                rightCol.add(btn("Disband party", ReceptionActionPayload.PARTY_DISBAND));
            }
        }

        rows = Math.max(1, Math.max(leftCol.size(), rightCol.size()));
        top = height / 2 - panelH() / 2;
        boolean twoCols = !rightCol.isEmpty();
        int y0 = top + 86;
        int leftX = twoCols ? width / 2 - COL - 8 : width / 2 - COL / 2, rightX = width / 2 + 8;
        for (int i = 0; i < leftCol.size(); i++) { Button b = leftCol.get(i); b.setPosition(leftX, y0 + i * 24); addRenderableWidget(b); }
        for (int i = 0; i < rightCol.size(); i++) { Button b = rightCol.get(i); b.setPosition(rightX, y0 + i * 24); addRenderableWidget(b); }

        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(width / 2 - 40, top + panelH() - 28, 80, 20).build());
    }

    private Button btn(String label, int action) {
        return Button.builder(Component.literal(label), b -> send(action)).size(COL, 20).build();
    }

    private void send(int action) {
        TrialScreen.lastGuild = d.guildId();
        PacketDistributor.sendToServer(new ReceptionActionPayload(d.guildId(), action));
        onClose();
    }

    private String speech() {
        if (typingParty) return "What's your party called?";
        if (d.canSubmit()) return "Oh, you've finished a bounty!";
        if (d.canAccept()) return "Here to accept a bounty?";
        if (d.isMember()) return "Welcome back.";
        if (d.members() >= d.maxMembers()) return "Sorry, we're full right now.";
        if (!d.joinBlock().isEmpty()) return d.joinBlock();
        if (!d.currentGuild().isEmpty()) return "Oh, a member of " + d.currentGuild() + "? Thinking of moving over?";
        return "Hi, welcome! What can I do for you?";
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(g);
        // drawn after the dimming so the panel stays bright
        int x = width / 2 - W / 2, y = top, h = panelH();
        g.fill(x - 3, y - 3, x + W + 3, y + h + 3, 0xFF5A4520);          // dark outer edge
        g.fill(x - 2, y - 2, x + W + 2, y + h + 2, GOLD);                // gold frame
        g.fill(x, y, x + W, y + h, PAPER);
        g.fill(x, y, x + W, y + 34, NAVY);                               // title bar
        g.fill(x, y + 34, x + W, y + 35, GOLD);
        // speech strip
        g.fill(x + 10, y + 42, x + W - 10, y + 62, PAPER_DARK);
        g.fill(x + 10, y + 42, x + 12, y + 62, GOLD);
        if (!typingParty) {
            boolean twoCols = d.licensed();
            if (twoCols) {
                header(g, width / 2 - COL / 2 - 8, y + 70, "Guild");
                header(g, width / 2 + COL / 2 + 8, y + 70, "Bounties & Party");
                g.fill(width / 2, y + 70, width / 2 + 1, y + 86 + rows * 24 - 4, 0x55806030);   // divider
            } else header(g, width / 2, y + 70, "Guild");
        }
    }

    private void header(GuiGraphics g, int cx, int y, String text) {
        int w = font.width(text);
        g.drawString(font, text, cx - w / 2, y, 0xFF6B4A1E, false);
        g.fill(cx - w / 2 - 6, y + 10, cx + w / 2 + 6, y + 11, GOLD);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = width / 2 - W / 2, y = top;
        g.drawCenteredString(font, d.guild(), width / 2, y + 7, CREAM);
        g.drawCenteredString(font, "Guild level " + d.level() + "   \u2022   " + d.members() + " / " + d.maxMembers() + " members", width / 2, y + 20, 0xFFB9C3DA);
        g.drawString(font, d.npcName() + ":", x + 18, y + 48, 0xFF6B4A1E, false);
        g.drawString(font, speech(), x + 22 + font.width(d.npcName() + ":"), y + 48, INK, false);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
