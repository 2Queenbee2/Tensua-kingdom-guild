package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.network.OpenReceptionPayload;
import com.queenbee.kingdomguild.network.ReceptionActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Joining a guild at the receptionist: the receptionist welcomes you and names the fee,
 * then you sign the guild charter with your mouse and receive your Guild Card.
 */
public class JoinScreen extends Screen {
    private static final int W = 300;
    private static final int GOLD = 0xFFD6AF60, CREAM = 0xFFF2E3BE, NAVY = 0xFF1C2742, INK = 0xFF2A1A0E, PAPER = 0xFFEADBB6, BROWN = 0xFF6B4A1E;
    private static final int PAD_W = 220, PAD_H = 56;

    private final OpenReceptionPayload d;
    private int step;                                   // 0 = welcome + fee, 1 = sign the charter
    private final List<List<int[]>> strokes = new ArrayList<>();   // pad-local points
    private List<int[]> current;
    private double ink;                                 // how much has been drawn (pixels)
    private Button signButton;

    public JoinScreen(OpenReceptionPayload d) {
        super(Component.literal("Join " + d.guild()));
        this.d = d;
    }

    private boolean transfer() { return !d.currentGuild().isEmpty(); }
    private String cost() { return transfer() ? d.transferCost() : d.regFee(); }
    private boolean free() { return "Free".equalsIgnoreCase(cost()); }
    private int panelH() { return step == 0 ? (transfer() ? 170 : 150) : (transfer() ? 268 : 238); }
    private int top() { return height / 2 - panelH() / 2; }
    private int padX() { return width / 2 - PAD_W / 2; }
    private int padY() { return top() + (transfer() ? 162 : 132); }

    @Override
    protected void init() {
        clearWidgets();
        int y = top() + panelH() - 30;
        if (step == 0) {
            addRenderableWidget(Button.builder(Component.literal(free() ? "Yes, please!" : "Pay " + cost()), b -> { step = 1; init(); })
                    .bounds(width / 2 - 140, y, 136, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Maybe later"), b -> onClose()).bounds(width / 2 + 4, y, 136, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.literal("Clear"), b -> { strokes.clear(); ink = 0; updateSign(); })
                    .bounds(width / 2 - 140, y, 80, 20).build());
            signButton = Button.builder(Component.literal("Sign & join"), b -> sign()).bounds(width / 2 - 52, y, 104, 20).build();
            addRenderableWidget(signButton);
            addRenderableWidget(Button.builder(Component.literal("Back"), b -> { step = 0; strokes.clear(); ink = 0; init(); })
                    .bounds(width / 2 + 60, y, 80, 20).build());
            updateSign();
        }
    }

    private void updateSign() { if (signButton != null) signButton.active = ink >= 40; }

    private void sign() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_WORK_CARTOGRAPHER, 1.0f));
        PacketDistributor.sendToServer(new ReceptionActionPayload(d.guildId(), ReceptionActionPayload.JOIN));
        onClose();
    }

    // ---------- drawing the signature ----------

    private boolean onPad(double mx, double my) {
        return mx >= padX() && mx < padX() + PAD_W && my >= padY() && my < padY() + PAD_H;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (step == 1 && button == 0 && onPad(mx, my)) {
            current = new ArrayList<>();
            current.add(new int[]{(int) mx - padX(), (int) my - padY()});
            strokes.add(current);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (current != null && button == 0) {
            int x = (int) Math.max(1, Math.min(PAD_W - 2, mx - padX()));
            int y = (int) Math.max(1, Math.min(PAD_H - 2, my - padY()));
            int[] last = current.get(current.size() - 1);
            double dist = Math.hypot(x - last[0], y - last[1]);
            if (dist >= 1) {
                current.add(new int[]{x, y});
                ink += dist;
                updateSign();
            }
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (current != null && button == 0) { current = null; return true; }
        return super.mouseReleased(mx, my, button);
    }

    // ---------- drawing ----------

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(g);
        int x = width / 2 - W / 2, y = top(), h = panelH();
        g.fill(x - 3, y - 3, x + W + 3, y + h + 3, 0xFF5A4520);
        g.fill(x - 2, y - 2, x + W + 2, y + h + 2, GOLD);
        g.fill(x, y, x + W, y + h, PAPER);
        g.fill(x, y, x + W, y + 22, NAVY);
        g.fill(x, y + 22, x + W, y + 23, GOLD);
        if (step == 1) {
            int px = padX(), py = padY();
            g.fill(px - 1, py - 1, px + PAD_W + 1, py + PAD_H + 1, 0xFFB89A62);
            g.fill(px, py, px + PAD_W, py + PAD_H, 0xFFF6EBCF);
            g.fill(px + 10, py + PAD_H - 14, px + PAD_W - 10, py + PAD_H - 13, 0xFF9C8058);   // signing line
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = width / 2 - W / 2, y = top();
        String name = minecraft.player == null ? "" : minecraft.player.getGameProfile().getName();
        if (step == 0) {
            g.drawCenteredString(font, d.guild(), width / 2, y + 7, CREAM);
            int ty = y + 32;
            g.drawString(font, d.npcName() + ":", x + 12, ty, BROWN, false);
            ty += 12;
            String msg = transfer()
                    ? "Moving over from " + d.currentGuild() + "? We'd be delighted to have you! To transfer, you'll sign a waiver giving up your membership of "
                      + d.currentGuild() + ", and pay our joining fee plus the asset transfer fee to move your Guild Card and records over"
                      + (free() ? "." : ": " + cost() + " in all.")
                    : "Oh, I'm so delighted to have you join us! "
                      + (free() ? "Joining is free, so let's get your Guild Card ready."
                                : "There's a small joining fee of " + cost() + ", and then we'll get your Guild Card ready.")
                      + " All that's left is to sign our charter.";
            for (FormattedCharSequence line : font.split(Component.literal(msg), W - 24)) { g.drawString(font, line, x + 12, ty, INK, false); ty += 10; }
        } else {
            g.drawCenteredString(font, (transfer() ? "Transfer Waiver & Charter of " : "Charter of ") + d.guild(), width / 2, y + 7, CREAM);
            int ty = y + 32;
            String oath = (transfer() ? "I, " + name + ", relinquish all rights and membership in " + d.currentGuild() + ", and " : "I, " + name + ", ")
                    + "pledge to serve " + d.guild() + " with honour: to take on bounties faithfully, "
                    + "to stand by my fellow adventurers, and to uphold the good name of the guild.";
            for (FormattedCharSequence line : font.split(Component.literal(oath), W - 24)) { g.drawString(font, line, x + 12, ty, INK, false); ty += 10; }
            ty += 3;
            for (FormattedCharSequence line : font.split(Component.literal("I understand I can't join, transfer to or found another guild for 24 hours after signing."), W - 24)) {
                g.drawString(font, line, x + 12, ty, 0xFF8A2A1A, false); ty += 10;
            }
            if (!free()) g.drawString(font, (transfer() ? "Joining + asset transfer fee: " : "Joining fee: ") + cost(), x + 12, padY() - 16, BROWN, false);

            int px = padX(), py = padY();
            g.drawString(font, "✖", px + 4, py + PAD_H - 24, 0xFF9C8058, false);
            if (strokes.isEmpty()) g.drawCenteredString(font, "Sign here with your mouse", width / 2, py + 18, 0xFFB8A27C);
            for (List<int[]> s : strokes) drawStroke(g, s, px, py);
            g.drawCenteredString(font, name, width / 2, py + PAD_H + 4, 0xFF7A5A3C);
        }
    }

    private void drawStroke(GuiGraphics g, List<int[]> s, int ox, int oy) {
        if (s.size() == 1) { int[] p = s.get(0); g.fill(ox + p[0], oy + p[1], ox + p[0] + 2, oy + p[1] + 2, 0xFF1A2A5A); return; }
        for (int i = 1; i < s.size(); i++) {
            int[] a = s.get(i - 1), b = s.get(i);
            int steps = (int) Math.max(1, Math.hypot(b[0] - a[0], b[1] - a[1]));
            for (int k = 0; k <= steps; k++) {
                int px = ox + a[0] + (b[0] - a[0]) * k / steps, py = oy + a[1] + (b[1] - a[1]) * k / steps;
                g.fill(px, py, px + 2, py + 2, 0xFF1A2A5A);   // blue-black ink
            }
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
