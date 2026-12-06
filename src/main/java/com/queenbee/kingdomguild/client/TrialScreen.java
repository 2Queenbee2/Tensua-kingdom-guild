package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.network.OpenTrialPayload;
import com.queenbee.kingdomguild.network.ReceptionActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** SS / SSS trial: what the receptionist says, the conditions with ticks and crosses, the fee, and Start. */
public class TrialScreen extends Screen {
    private static final int W = 300;
    private static final int GOLD = 0xFFD6AF60, CREAM = 0xFFF2E3BE, NAVY = 0xFF1C2742, INK = 0xFF3C2414, PAPER = 0xFFEADBB6;
    private final OpenTrialPayload d;
    private List<FormattedCharSequence> speech;

    public TrialScreen(OpenTrialPayload d) {
        super(Component.literal(d.rank() + " Trial"));
        this.d = d;
    }

    private int top() { return height / 2 - panelH() / 2; }

    private int panelH() { return 40 + speechH() + 12 + d.reqs().size() * 12 + 62; }

    private int speechH() { return speech == null ? 0 : speech.size() * 10; }

    @Override
    protected void init() {
        speech = font.split(Component.literal(d.message()), W - 24);
        int y = top() + panelH() - 28;
        Button start = Button.builder(Component.literal("Start Trial"), b -> {
            // the guild id isn't needed: the server checks the receptionist the player just talked to
            PacketDistributor.sendToServer(new ReceptionActionPayload(lastGuild, ReceptionActionPayload.START_TRIAL));
            onClose();
        }).bounds(width / 2 - 104, y, 100, 20).build();
        start.active = d.canStart();
        addRenderableWidget(start);
        addRenderableWidget(Button.builder(Component.literal("Not yet"), b -> onClose()).bounds(width / 2 + 4, y, 100, 20).build());
    }

    /** Set by the reception screen so the start request names the guild the player is at. */
    static String lastGuild = "";

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = width / 2 - W / 2, y = top();
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, d.rank() + " Trial", width / 2, y + 7, CREAM);

        int ty = y + 30;
        g.drawString(font, d.npcName() + ":", x + 12, ty, INK, false);
        ty += 11;
        for (FormattedCharSequence line : speech) { g.drawString(font, line, x + 12, ty, 0xFF2A1A0E, false); ty += 10; }
        ty += 6;
        for (OpenTrialPayload.Req r : d.reqs()) {
            g.drawString(font, r.met() ? "✔" : "✘", x + 14, ty, r.met() ? 0xFF2E8B3A : 0xFFB02A2A, false);
            g.drawString(font, r.label(), x + 28, ty, r.met() ? INK : 0xFF8A3020, false);
            ty += 12;
        }
        ty += 2;
        g.drawString(font, "Fee: " + d.fee(), x + 12, ty, INK, false);
        g.drawString(font, "Time limit: " + d.minutes() + " min   |   Wait after failing: " + d.cooldownHours() + "h", x + 12, ty + 11, 0xFF4A3420, false);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(g);
        // the panel goes here, after the dimming, so it stays bright and readable
        int x = width / 2 - W / 2, y = top(), h = panelH();
        g.fill(x - 2, y - 2, x + W + 2, y + h + 2, GOLD);
        g.fill(x, y, x + W, y + h, PAPER);
        g.fill(x, y, x + W, y + 22, NAVY);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
