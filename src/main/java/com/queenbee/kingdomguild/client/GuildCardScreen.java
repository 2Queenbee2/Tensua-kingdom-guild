package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.network.OpenCardPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Full-screen view of the player's Guild Card. */
public class GuildCardScreen extends Screen {
    private static final int W = 240, H = 150;
    private final OpenCardPayload card;

    public GuildCardScreen(OpenCardPayload card) {
        super(Component.literal("Guild Card"));
        this.card = card;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                .bounds(width / 2 - 40, height / 2 + H / 2 + 8, 80, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = width / 2 - W / 2, y = height / 2 - H / 2;
        int accent = 0xFF000000 | card.rankColor();

        // card body with a rank-coloured frame
        g.fill(x - 2, y - 2, x + W + 2, y + H + 2, accent);
        g.fill(x, y, x + W, y + H, 0xFF1B1626);
        g.fill(x, y, x + W, y + 22, 0xFF2A2140);
        g.drawString(font, card.guild().toUpperCase(), x + 8, y + 7, 0xFFE8C46A, false);
        g.drawString(font, "GUILD CARD", x + W - 8 - font.width("GUILD CARD"), y + 7, 0xFF8F86A6, false);

        // big rank badge
        int bx = x + W - 70, by = y + 34;
        g.fill(bx, by, bx + 58, by + 58, accent);
        g.fill(bx + 2, by + 2, bx + 56, by + 56, 0xFF120E1A);
        g.pose().pushPose();
        float scale = card.rank().length() >= 3 ? 2.0f : 3.0f;
        g.pose().translate(bx + 29, by + 29 - 4 * scale, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, card.rank(), -font.width(card.rank()) / 2, 0, accent, false);
        g.pose().popPose();
        g.drawCenteredString(font, "RANK", bx + 29, by + 62, 0xFF8F86A6);

        // holder details
        int tx = x + 10, ty = y + 34;
        label(g, "NAME", card.name(), tx, ty);
        label(g, "KINGDOM", card.kingdom(), tx, ty + 26);

        // exp bar
        int barY = y + H - 26, barW = W - 20;
        String exp = card.nextExp() < 0 ? card.exp() + " EXP  (max EXP rank)" : card.exp() + " / " + card.nextExp() + " EXP";
        g.drawString(font, exp, tx, barY - 11, 0xFFCFC8E0, false);
        g.fill(tx, barY, tx + barW, barY + 8, 0xFF0C0912);
        float pct = card.nextExp() <= 0 ? 1f : Math.min(1f, card.exp() / (float) card.nextExp());
        g.fill(tx + 1, barY + 1, tx + 1 + (int) ((barW - 2) * pct), barY + 7, accent);
    }

    private void label(GuiGraphics g, String key, String value, int x, int y) {
        g.drawString(font, key, x, y, 0xFF8F86A6, false);
        g.drawString(font, value, x, y + 10, 0xFFFFFFFF, false);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
