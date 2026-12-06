package com.queenbee.kingdomguild.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.queenbee.kingdomguild.KingdomGuild;
import com.queenbee.kingdomguild.network.OpenCardPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Full-screen Guild Card: painted card texture with the holder's face, details, rank seal and EXP bar. */
public class GuildCardScreen extends Screen {
    private static final ResourceLocation CARD = ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "textures/gui/guild_card.png");
    private static final ResourceLocation SEAL = ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "textures/gui/rank_seal.png");
    private static final int W = 256, H = 160;
    private static final int GOLD = 0xFFE8C46A, MUTED = 0xFFAA9BBE, WHITE = 0xFFFFFFFF, INK = 0xFF140F28;

    private final OpenCardPayload card;

    public GuildCardScreen(OpenCardPayload card) {
        super(Component.literal("Guild Card"));
        this.card = card;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = (width - W) / 2, y = (height - H) / 2;
        int rgb = card.rankColor() & 0xFFFFFF;
        int accent = 0xFF000000 | rgb;

        RenderSystem.enableBlend();
        g.blit(CARD, x, y, W, H, 0, 0, 512, 320, 512, 320);

        // header
        drawScaledCentered(g, fit(card.guild().toUpperCase(), 150), x + W / 2, y + 16, 1.25f, GOLD, true);
        g.drawCenteredString(font, "ADVENTURER LICENSE", x + W / 2, y + 33, MUTED);

        // holder's face in the photo frame
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) PlayerFaceRenderer.draw(g, mc.player.getSkin(), x + 20, y + 48, 44);

        // details
        g.drawString(font, "NAME", x + 80, y + 46, MUTED, false);
        g.drawString(font, fit(card.name(), 90), x + 80, y + 56, WHITE, true);
        g.drawString(font, "KINGDOM", x + 80, y + 74, MUTED, false);
        g.drawString(font, fit(card.kingdom(), 90), x + 80, y + 84, WHITE, true);

        // rank seal tinted with the rank colour
        g.setColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, 1f);
        g.blit(SEAL, x + 178, y + 40, 64, 64, 0, 0, 128, 128, 128, 128);
        g.setColor(1f, 1f, 1f, 1f);
        String rank = card.rank();
        float scale = rank.length() <= 1 ? 3.5f : rank.length() == 2 ? 2.6f : 1.9f;
        drawScaledCentered(g, rank, x + 210, y + 72 - (int) (4.5f * scale), scale, INK, false);
        g.drawCenteredString(font, "RANK", x + 210, y + 108, MUTED);

        // EXP
        boolean max = card.nextExp() < 0;
        String exp = max ? card.exp() + " EXP" : card.exp() + " / " + card.nextExp() + " EXP";
        g.drawString(font, exp, x + 16, y + 113, 0xFFE1D7F0, true);
        String next = max ? "Max EXP rank" : "Next: " + card.nextRank();
        g.drawString(font, next, x + 240 - font.width(next), y + 113, MUTED, false);
        float pct = max || card.nextExp() <= 0 ? 1f : Math.min(1f, card.exp() / (float) card.nextExp());
        int fill = (int) (220 * pct);
        if (fill > 0) {
            g.fill(x + 18, y + 126, x + 18 + fill, y + 132, accent);
            g.fill(x + 18, y + 126, x + 18 + fill, y + 127, 0x40FFFFFF); // highlight
        }

        g.drawCenteredString(font, "Soulbound to its holder", x + W / 2, y + 147, MUTED);
        g.drawCenteredString(font, "Press Esc to close", x + W / 2, y + H + 6, 0xFF8A8A8A);
    }

    private String fit(String s, int maxWidth) {
        if (font.width(s) <= maxWidth) return s;
        return font.plainSubstrByWidth(s, maxWidth - font.width("...")) + "...";
    }

    private void drawScaledCentered(GuiGraphics g, String s, int cx, int y, float scale, int color, boolean shadow) {
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, s, -font.width(s) / 2, 0, color, shadow);
        g.pose().popPose();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
