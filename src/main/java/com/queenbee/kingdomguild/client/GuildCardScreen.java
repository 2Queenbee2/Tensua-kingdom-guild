package com.queenbee.kingdomguild.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.queenbee.kingdomguild.KingdomGuild;
import com.queenbee.kingdomguild.network.OpenCardPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Guild Card screen drawn over QueenBee's card art (textures/gui/guild_card.png, 768x500).
 * All positions below are in "art pixels" of the 1506x981 master image and are scaled to the screen.
 */
public class GuildCardScreen extends Screen {
    private static final ResourceLocation CARD = ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "textures/gui/guild_card.png");
    private static final int ART_W = 1506, ART_H = 981, TEX_W = 768, TEX_H = 500;

    private static final int INK = 0xFF3C2414;      // dark brown text on parchment
    private static final int INK_SOFT = 0xFF7A5A3C;
    private static final int CREAM = 0xFFF2E3BE;    // text on the navy banner

    private final OpenCardPayload card;
    private int left, top;
    private float s;    // gui units per art pixel

    public GuildCardScreen(OpenCardPayload card) {
        super(Component.literal("Guild Card"));
        this.card = card;
    }

    @Override
    protected void init() {
        float w = Math.min(400f, width - 16f);
        float h = w * ART_H / ART_W;
        if (h > height - 24f) { h = height - 24f; w = h * ART_W / ART_H; }
        s = w / ART_W;
        left = (int) ((width - w) / 2);
        top = (int) ((height - h) / 2);
    }

    /** Text scales are designed for a 400-wide card; this keeps them in proportion on smaller screens. */
    private float k() { return s / (400f / ART_W); }

    private int ax(float artX) { return left + Math.round(artX * s); }
    private int ay(float artY) { return top + Math.round(artY * s); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int w = Math.round(ART_W * s), h = Math.round(ART_H * s);

        RenderSystem.enableBlend();
        g.blit(CARD, left, top, w, h, 0, 0, TEX_W, TEX_H, TEX_W, TEX_H);

        // player model in the portrait frame
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            int x1 = ax(110), y1 = ay(92), x2 = ax(452), y2 = ay(482);
            int scale = Math.max(10, Math.round((y2 - y1) / 1.95f));
            // look straight ahead: pretend the mouse sits level with the model's eyes
            float lookX = (x1 + x2) / 2f, lookY = y1 + (y2 - y1) * 0.30f;
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, x1, y1, x2, y2, scale, 0.0625f, lookX, lookY, mc.player);
        }

        // player name (parchment bar, after the person icon)
        float nameScale = fitScale(card.name(), 1.7f * k(), 690 * s);
        text(g, card.name(), ax(650), ay(78), nameScale, INK, false, false);

        // guild name centred in the navy banner
        // 1.8x fits GuildConfig.GUILD_NAME_HARD_MAX (15) of the widest letters, so allowed names never shrink
        float guildScale = fitScale(card.guild(), 1.8f * k(), 620 * s);
        text(g, card.guild(), ax(1062), ay(264), guildScale, CREAM, true, true);

        // rank after the painted "Rank:"
        int rankColor = 0xFF000000 | (card.rankColor() & 0xFFFFFF);
        outlined(g, card.rank(), ax(940), ay(459), (card.rank().length() > 2 ? 2.0f : 2.4f) * k(), rankColor);

        // EXP bar
        boolean max = card.nextExp() < 0;
        float pct = max || card.nextExp() <= 0 ? 1f : Math.min(1f, card.exp() / (float) card.nextExp());
        int bx1 = ax(592), by1 = ay(523), bx2 = ax(1197), by2 = ay(549);
        int fill = Math.round((bx2 - bx1) * pct);
        if (fill > 0) {
            g.fill(bx1, by1, bx1 + fill, by2, rankColor);
            g.fill(bx1, by1, bx1 + fill, by1 + Math.max(1, (by2 - by1) / 3), 0x38FFFFFF);
        }
        String exp = max ? card.exp() + " EXP" : card.exp() + " / " + card.nextExp() + " EXP";
        float expScale = Math.min(1f, (by2 - by1 + 2) / 9f);
        text(g, exp, (bx1 + bx2) / 2, (by1 + by2) / 2, expScale, 0xFFFFFFFF, true, true);
        String next = max ? "MAX" : "Next: " + card.nextRank();
        text(g, next, ax(1236), ay(543), fitScale(next, 1.1f * k(), 200 * s), INK, false, false);

        // currently on quest (filled in by the bounty board)
        if (card.quest().isEmpty()) {
            text(g, "No active quest", ax(110), ay(770), 1.3f * k(), INK_SOFT, false, false);
            text(g, "Take a bounty from a Bounty Board to see it here.", ax(110), ay(830), fitScale("Take a bounty from a Bounty Board to see it here.", 1f * k(), 1100 * s), INK_SOFT, false, false);
        } else {
            text(g, card.quest(), ax(110), ay(770), fitScale(card.quest(), 1.3f * k(), 1250 * s), INK, false, false);
            text(g, card.questProgress(), ax(110), ay(830), fitScale(card.questProgress(), 1f * k(), 1250 * s), INK_SOFT, false, false);
        }

        g.drawCenteredString(font, "Press Esc to close", width / 2, top + h + 4, 0xFF9A9A9A);
    }

    /** Largest scale up to max at which s fits in maxWidth gui units. */
    private float fitScale(String str, float max, float maxWidth) {
        int w = Math.max(1, font.width(str));
        return Math.min(max, maxWidth / w);
    }

    /** Draws text with its left edge (or centre) at x and its vertical centre at cy. */
    private void text(GuiGraphics g, String str, int x, int cy, float scale, int color, boolean centered, boolean shadow) {
        g.pose().pushPose();
        g.pose().translate(x, cy - 4 * scale, 0);
        g.pose().scale(scale, scale, 1f);
        int dx = centered ? -font.width(str) / 2 : 0;
        g.drawString(font, str, dx, 0, color, shadow);
        g.pose().popPose();
    }

    /** Coloured text with a dark outline so light rank colours stay readable on parchment. */
    private void outlined(GuiGraphics g, String str, int x, int cy, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, cy - 4 * scale, 0);
        g.pose().scale(scale, scale, 1f);
        // thin outline: offsets shrink with the scale so it stays about one screen pixel wide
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
