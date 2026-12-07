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
            int px, py; float maxW, sc;
            if (L.party != null) {
                px = ax(L.party.x); py = ay(L.party.cy);
                maxW = (L.party.maxWidth > 0 ? L.party.maxWidth : 140) * s; sc = L.party.scale * k();
            } else if (L.rank != null && L.rank.draw) {
                float rs = (card.rank().length() > 2 ? 2.0f : L.rank.scale) * k();
                px = ax(L.rank.x) + Math.round(font.width(card.rank()) * rs) + Math.round(10 * u());
                py = ay(L.rank.cy);
                maxW = L.bar != null ? ax(L.bar[2]) - px + 60 * u() : 200 * u(); sc = 2.2f * k();
            } else { px = -1; py = 0; maxW = 0; sc = 0; }
            if (px >= 0) drawPartyPlaque(g, card.party(), px, py, maxW);
        }

        g.drawCenteredString(font, "Press Esc to close", width / 2, top + h + 4, 0xFF9A9A9A);
    }

    /** A two-part plaque: a gold "PARTY" tab and a crimson ribbon with the party name, in the card's colours. */
    private void drawPartyPlaque(GuiGraphics g, String name, int x, int cy, float maxW) {
        int H = Math.max(16, Math.round(28 * u()));
        float ts = H * 0.55f / 8f;                // name text scale
        int pad = Math.max(3, Math.round(6 * u()));
        float tagScale = ts * 0.62f;
        String tag = "PARTY";
        int tagW = Math.round(font.width(tag) * tagScale) + pad * 2;
        int nameW = Math.round(font.width(name) * ts) + pad * 2;
        if (tagW + nameW > maxW) {               // long names shrink to fit
            float room = Math.max(10, maxW - tagW - pad * 2);
            ts = Math.min(ts, room / Math.max(1, font.width(name)));
            nameW = Math.round(font.width(name) * ts) + pad * 2;
        }
        int y1 = cy - H / 2, y2 = y1 + H;
        int x2 = x + tagW + nameW;
        int GOLD = 0xFFD6AF60, GOLD_DARK = 0xFF8A6A2C, EDGE = 0xFF3A200C;
        int RED = L.partyColor(0xFF7A1A1A), RED_DARK = shade(RED, 0.72f), RED_LIGHT = shade(RED, 1.22f);
        // outer edge + gold frame
        g.fill(x - 2, y1 - 2, x2 + 2, y2 + 2, EDGE);
        g.fill(x - 1, y1 - 1, x2 + 1, y2 + 1, GOLD);
        // gold tab
        g.fill(x, y1, x + tagW, y2, GOLD);
        g.fill(x, y2 - Math.max(1, H / 6), x + tagW, y2, GOLD_DARK);
        // crimson ribbon with a soft highlight
        g.fill(x + tagW, y1, x2, y2, RED);
        g.fill(x + tagW, y1, x2, y1 + Math.max(1, H / 5), RED_LIGHT);
        g.fill(x + tagW, y2 - Math.max(1, H / 6), x2, y2, RED_DARK);
        g.fill(x + tagW, y1, x + tagW + 1, y2, EDGE);   // divider
        // text
        g.pose().pushPose();
        g.pose().translate(x + pad, cy - 4 * tagScale + 0.5f, 0);
        g.pose().scale(tagScale, tagScale, 1f);
        g.drawString(font, tag, 0, 0, 0xFF3A200C, false);
        g.pose().popPose();
        g.pose().pushPose();
        g.pose().translate(x + tagW + pad, cy - 4 * ts, 0);
        g.pose().scale(ts, ts, 1f);
        g.drawString(font, name, 0, 0, 0xFFF2E3BE, true);
        g.pose().popPose();
    }

    /** Screen pixels per unit of the SS/SSS card art, so the plaque is the same size on every card design. */
    private float u() { return k() * 400f / 756f; }

    private static int shade(int argb, float f) {
        int r = Math.min(255, Math.round(((argb >> 16) & 255) * f)), gr = Math.min(255, Math.round(((argb >> 8) & 255) * f)), b = Math.min(255, Math.round((argb & 255) * f));
        return 0xFF000000 | (r << 16) | (gr << 8) | b;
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
