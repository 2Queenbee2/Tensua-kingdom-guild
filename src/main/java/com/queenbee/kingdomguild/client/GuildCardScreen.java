package com.queenbee.kingdomguild.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.queenbee.kingdomguild.network.OpenCardPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

/** The Guild Card, drawn over the card art for the holder's rank (see CardLayout and card_layouts/*.json). */
public class GuildCardScreen extends Screen {
    private static final int INK = 0xFF3C2414;      // dark brown text on parchment
    private static final int INK_SOFT = 0xFF7A5A3C;
    private static final int CREAM = 0xFFF2E3BE;    // text on the banner

    private final OpenCardPayload card;
    private CardLayout L;
    private int left, top;
    private float s;    // gui units per art pixel

    public GuildCardScreen(OpenCardPayload card) {
        super(Component.literal("Guild Card"));
        this.card = card;
    }

    @Override
    protected void init() {
        L = CardLayout.forRank(card.rank());
        float w = Math.min(400f, width - 16f);
        float h = w * L.artHeight / L.artWidth;
        if (h > height - 24f) { h = height - 24f; w = h * L.artWidth / L.artHeight; }
        s = w / L.artWidth;
        left = (int) ((width - w) / 2);
        top = (int) ((height - h) / 2);
    }

    /** Text scales are designed for a 400-wide card; this keeps them in proportion when the card is smaller. */
    private float k() { return s * L.artWidth / 400f; }

    private int ax(float artX) { return left + Math.round(artX * s); }
    private int ay(float artY) { return top + Math.round(artY * s); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int w = Math.round(L.artWidth * s), h = Math.round(L.artHeight * s);

        RenderSystem.enableBlend();
        g.blit(L.textureId(), left, top, w, h, 0, 0, L.texWidth, L.texHeight, L.texWidth, L.texHeight);

        // player model in the portrait frame, looking straight ahead
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && L.portrait != null) {
            int x1 = ax(L.portrait[0]), y1 = ay(L.portrait[1]), x2 = ax(L.portrait[2]), y2 = ay(L.portrait[3]);
            int scale = Math.max(10, Math.round((y2 - y1) / 1.95f));
            float lookX = (x1 + x2) / 2f, lookY = y1 + (y2 - y1) * 0.30f;
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, x1, y1, x2, y2, scale, 0.0625f, lookX, lookY, mc.player);
        }

        if (L.name != null)
            text(g, card.name(), ax(L.name.x), ay(L.name.cy), fitScale(card.name(), L.name.scale * k(), L.name.maxWidth * s), INK, false, false);
        if (L.guild != null)
            text(g, card.guild(), ax(L.guild.cx), ay(L.guild.cy), fitScale(card.guild(), L.guild.scale * k(), L.guild.maxWidth * s), CREAM, true, true);

        int rankColor = 0xFF000000 | (card.rankColor() & 0xFFFFFF);
        if (L.rank != null && L.rank.draw)
            outlined(g, card.rank(), ax(L.rank.x), ay(L.rank.cy), (card.rank().length() > 2 ? 2.0f : L.rank.scale) * k(), rankColor);

        // EXP bar
        boolean max = card.nextExp() < 0;
        if (L.bar != null) {
            float pct = max || card.nextExp() <= 0 ? 1f : Math.min(1f, card.exp() / (float) card.nextExp());
            int bx1 = ax(L.bar[0]), by1 = ay(L.bar[1]), bx2 = ax(L.bar[2]), by2 = ay(L.bar[3]);
            int fill = Math.round((bx2 - bx1) * pct);
            int barColor = L.barColor(rankColor);
            if (fill > 0) {
                g.fill(bx1, by1, bx1 + fill, by2, barColor);
                g.fill(bx1, by1, bx1 + fill, by1 + Math.max(1, (by2 - by1) / 3), 0x38FFFFFF);
            }
            String exp = max ? card.exp() + " EXP" : card.exp() + " / " + card.nextExp() + " EXP";
            float expScale = Math.min(1f, (by2 - by1 + 2) / 9f);
            text(g, exp, (bx1 + bx2) / 2, (by1 + by2) / 2, expScale, 0xFFFFFFFF, true, true);
        }
        if (L.next != null) {
            String next = max ? "MAX" : "Next: " + card.nextRank();
            text(g, next, ax(L.next.x), ay(L.next.cy), fitScale(next, L.next.scale * k(), L.next.maxWidth * s), INK, false, false);
        }

        // currently on quest
        if (L.quest != null) {
            String l1 = card.quest().isEmpty() ? "No active quest" : card.quest();
            String l2 = card.quest().isEmpty() ? "Take a bounty from a Bounty Board to see it here." : card.questProgress();
            text(g, l1, ax(L.quest.x), ay(L.quest.cy1), fitScale(l1, 1.3f * k(), L.quest.maxWidth * s), card.quest().isEmpty() ? INK_SOFT : INK, false, false);
            text(g, l2, ax(L.quest.x), ay(L.quest.cy2), fitScale(l2, 1f * k(), L.quest.maxWidth * s), INK_SOFT, false, false);
        }
        // party, beside the rank
        if (!card.party().isEmpty()) {
            String label = "Party: " + card.party();
            net.minecraft.network.chat.Component bold = net.minecraft.network.chat.Component.literal(label);   // same plain font as the guild title (bold looked clumped)
            int px, py; float maxW, sc;
            if (L.party != null) {
                px = ax(L.party.x); py = ay(L.party.cy);
                maxW = (L.party.maxWidth > 0 ? L.party.maxWidth : 140) * s; sc = L.party.scale * k();
            } else if (L.rank != null && L.rank.draw) {
                float rs = (card.rank().length() > 2 ? 2.0f : L.rank.scale) * k();
                px = ax(L.rank.x) + Math.round(font.width(card.rank()) * rs) + Math.round(8 * k());
                py = ay(L.rank.cy);
                maxW = L.bar != null ? ax(L.bar[2]) - px + 60 * s : 200 * s; sc = 2.2f * k();
            } else { px = -1; py = 0; maxW = 0; sc = 0; }
            if (px >= 0) {
                int bw = Math.max(1, font.width(bold));
                float scale = Math.min(sc, maxW / bw);
                g.pose().pushPose();
                g.pose().translate(px, py - 4 * scale, 0);
                g.pose().scale(scale, scale, 1f);
                g.drawString(font, bold, 0, 0, 0xFF5A1414, false);
                g.pose().popPose();
            }
        }

        g.drawCenteredString(font, "Press Esc to close", width / 2, top + h + 4, 0xFF9A9A9A);
    }

    private float fitScale(String str, float max, float maxWidth) {
        int w = Math.max(1, font.width(str));
        return Math.min(max, maxWidth / w);
    }

    private void text(GuiGraphics g, String str, int x, int cy, float scale, int color, boolean centered, boolean shadow) {
        g.pose().pushPose();
        g.pose().translate(x, cy - 4 * scale, 0);
        g.pose().scale(scale, scale, 1f);
        int dx = centered ? -font.width(str) / 2 : 0;
        g.drawString(font, str, dx, 0, color, shadow);
        g.pose().popPose();
    }

    private void outlined(GuiGraphics g, String str, int x, int cy, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, cy - 4 * scale, 0);
        g.pose().scale(scale, scale, 1f);
        float o = Math.max(0.35f, 0.9f / scale);
        float[][] offs = {{-o, 0}, {o, 0}, {0, -o}, {0, o}};
        for (float[] f : offs) {
            g.pose().pushPose();
            g.pose().translate(f[0], f[1], 0);
            g.drawString(font, str, 0, 0, 0xFF2A1A10, false);
            g.pose().popPose();
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 0.1f);
        g.drawString(font, str, 0, 0, color, false);
        g.pose().popPose();
        g.pose().popPose();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
