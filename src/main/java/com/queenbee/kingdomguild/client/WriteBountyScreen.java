package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.bounty.WriteBountyMenu;
import com.queenbee.kingdomguild.network.SignBountyPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/** Write a bounty: type, target, amount, rank and up to 3 reward stacks. */
public class WriteBountyScreen extends AbstractContainerScreen<WriteBountyMenu> {
    private static final String[] RANKS = {"F", "E", "D", "C", "B", "A", "S"};
    private int type;   // 0 hunt, 1 gather
    private int rank;
    private EditBox target, amount;
    private Button typeBtn, rankBtn;

    public WriteBountyScreen(WriteBountyMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 176;
        imageHeight = 206;
        inventoryLabelY = 112;
        titleLabelY = 6;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos, y = topPos;
        typeBtn = addRenderableWidget(Button.builder(typeLabel(), b -> { type = 1 - type; b.setMessage(typeLabel()); updateHint(); })
                .bounds(x + 8, y + 18, 78, 18).build());
        rankBtn = addRenderableWidget(Button.builder(rankLabel(), b -> { rank = (rank + 1) % RANKS.length; b.setMessage(rankLabel()); })
                .bounds(x + 90, y + 18, 78, 18).build());
        target = addRenderableWidget(new EditBox(font, x + 8, y + 42, 160, 16, Component.literal("Target")));
        target.setMaxLength(64);
        amount = addRenderableWidget(new EditBox(font, x + 8, y + 64, 50, 16, Component.literal("Amount")));
        amount.setMaxLength(4);
        amount.setFilter(s -> s.isEmpty() || s.matches("\\d+"));
        amount.setValue("10");
        updateHint();
        addRenderableWidget(Button.builder(Component.literal("Sign"), b -> sign()).bounds(x + 110, y + 63, 58, 18).build());
    }

    private Component typeLabel() { return Component.literal(type == 0 ? "Type: Hunt" : "Type: Gather"); }

    private Component rankLabel() { return Component.literal("Rank: " + RANKS[rank]); }

    private void updateHint() {
        target.setHint(Component.literal(type == 0 ? "Creature, e.g. zombie or tensura:goblin" : "Item, e.g. iron_ingot"));
    }

    private void sign() {
        int n;
        try { n = Integer.parseInt(amount.getValue()); } catch (NumberFormatException e) { n = 0; }
        PacketDistributor.sendToServer(new SignBountyPayload(type, target.getValue(), n, RANKS[rank]));
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256) { onClose(); return true; }   // Esc
        if (target.isFocused() || amount.isFocused()) {
            // keep the inventory key (E) from closing the screen while typing
            return getFocused() != null && getFocused().keyPressed(key, scan, mods) || true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2A2018);
        g.fill(x + 2, y + 2, x + imageWidth - 2, y + 106, 0xFFEADBB6);   // paper
        g.fill(x + 2, y + 108, x + imageWidth - 2, y + imageHeight - 2, 0xFFC6C6C6);  // inventory panel
        for (int i = 0; i < WriteBountyMenu.REWARD_SLOTS; i++) slot(g, x + 61 + i * 18, y + 91);
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) slot(g, x + 7 + c * 18, y + 123 + r * 18);
        for (int c = 0; c < 9; c++) slot(g, x + 7 + c * 18, y + 181);
    }

    private static void slot(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
        g.fill(x + 1, y + 1, x + 18, y + 18, 0xFFFFFFFF);
        g.fill(x + 1, y + 1, x + 17, y + 17, 0xFF8B8B8B);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelY == 6 ? 8 : titleLabelX, 6, 0xFF3C2414, false);
        g.drawString(font, "Amount", 62, 68, 0xFF7A5A3C, false);
        g.drawString(font, "Rewards:", 8, 96, 0xFF3C2414, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFF404040, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
