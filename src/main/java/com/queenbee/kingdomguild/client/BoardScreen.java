package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.network.BoardActionPayload;
import com.queenbee.kingdomguild.network.OpenBoardPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** The pinned bounties on a board, as paper notes. */
public class BoardScreen extends Screen {
    private static final int W = 300, ROW = 30, PER_PAGE = 6;
    private static final int[] RANK_COLORS = {0xFF8A8A8A, 0xFF5A5A5A, 0xFF2E8B3A, 0xFF1F8FA0, 0xFF3050C8, 0xFF9A3FB8, 0xFFC08A10};
    private static final String RANKS = "FEDCBAS";
    private final OpenBoardPayload d;
    private int page;

    public BoardScreen(OpenBoardPayload d) {
        super(Component.literal("Bounty Board"));
        this.d = d;
    }

    private int top() { return height / 2 - (PER_PAGE * ROW) / 2 - 10; }

    @Override
    protected void init() {
        clearWidgets();
        int x = width / 2 - W / 2, y = top() + 24;
        List<OpenBoardPayload.Entry> list = d.entries();
        int start = page * PER_PAGE;
        for (int i = start; i < Math.min(list.size(), start + PER_PAGE); i++) {
            OpenBoardPayload.Entry e = list.get(i);
            int ry = y + (i - start) * ROW;
            if (e.mine()) {
                addRenderableWidget(Button.builder(Component.literal("Withdraw"), b -> act(e, BoardActionPayload.WITHDRAW)).bounds(x + W - 66, ry + 5, 60, 18).build());
            } else if (d.canPartyTake()) {
                addRenderableWidget(Button.builder(Component.literal("Solo"), b -> act(e, BoardActionPayload.TAKE)).bounds(x + W - 98, ry + 5, 44, 18).build());
                addRenderableWidget(Button.builder(Component.literal("Party"), b -> act(e, BoardActionPayload.TAKE_PARTY)).bounds(x + W - 50, ry + 5, 44, 18).build());
            } else {
                addRenderableWidget(Button.builder(Component.literal("Take"), b -> act(e, BoardActionPayload.TAKE)).bounds(x + W - 66, ry + 5, 60, 18).build());
            }
        }
        int pages = Math.max(1, (list.size() + PER_PAGE - 1) / PER_PAGE);
        int by = y + PER_PAGE * ROW + 6;
        if (pages > 1) {
            Button prev = Button.builder(Component.literal("<"), b -> { page--; init(); }).bounds(x, by, 20, 20).build();
            prev.active = page > 0;
            addRenderableWidget(prev);
            Button next = Button.builder(Component.literal(">"), b -> { page++; init(); }).bounds(x + 24, by, 20, 20).build();
            next.active = page < pages - 1;
            addRenderableWidget(next);
        }
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(x + W - 60, by, 60, 20).build());
    }

    private void act(OpenBoardPayload.Entry e, int action) {
        PacketDistributor.sendToServer(new BoardActionPayload(d.boardId(), e.id(), action));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = width / 2 - W / 2, y = top();
        int h = PER_PAGE * ROW + 58;
        // cork-board style backing
        g.fill(x - 4, y - 4, x + W + 4, y + h + 4, 0xFF3B2414);
        g.fill(x, y, x + W, y + h, 0xFF6B4226);
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, d.guild() + " - Bounty Board", width / 2, y + 7, 0xFFF2E3BE);
        g.drawString(font, d.entries().size() + " / " + d.capacity(), x + W - 8 - font.width(d.entries().size() + " / " + d.capacity()), y + 7, 0xFFD6C29A, false);

        List<OpenBoardPayload.Entry> list = d.entries();
        if (list.isEmpty()) {
            g.drawCenteredString(font, "No bounties pinned. Right-click with a signed Bounty Paper to post one.", width / 2, y + 60, 0xFFE8DCC0);
        }
        int start = page * PER_PAGE;
        for (int i = start; i < Math.min(list.size(), start + PER_PAGE); i++) {
            OpenBoardPayload.Entry e = list.get(i);
            int ry = y + 24 + (i - start) * ROW;
            // paper note
            g.fill(x + 6, ry + 1, x + W - 6, ry + ROW - 2, 0xFFEADBB6);
            g.fill(x + 6, ry + ROW - 3, x + W - 6, ry + ROW - 2, 0xFFC9B48A);
            g.fill(x + W / 2 - 2, ry - 1, x + W / 2 + 2, ry + 3, 0xFF9A2A2A); // pin
            int ri = RANKS.indexOf(e.rank());
            int rc = ri >= 0 ? RANK_COLORS[ri] : 0xFF3C2414;
            g.fill(x + 10, ry + 5, x + 28, ry + 23, rc);
            g.drawCenteredString(font, e.rank(), x + 19, ry + 10, 0xFFFFFFFF);
            String title = "ESCORT".equals(e.type()) ? "Protect " + e.amount() + "m: " + name(e.target())
                    : ("HUNT".equals(e.type()) ? "Hunt " : "Gather ") + e.amount() + "x " + name(e.target());
            g.drawString(font, fit(title, W - 140), x + 34, ry + 5, 0xFF3C2414, false);
            g.drawString(font, fit("Reward: " + e.reward() + (e.msLeft() > 0 ? "  \u2022  " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(e.msLeft()) + " left" : ""), W - 140), x + 34, ry + 16, 0xFF7A5A3C, false);
            if (mouseX >= x + 6 && mouseX < x + W - 102 && mouseY >= ry && mouseY < ry + ROW) {
                List<Component> tip = new java.util.ArrayList<>(List.of(Component.literal(title), Component.literal("Rank " + e.rank()),
                        Component.literal("Reward: " + e.reward()), Component.literal("Posted by " + e.poster())));
                if (e.msLeft() > 0) tip.add(Component.literal("Expires in " + com.queenbee.kingdomguild.bounty.BountyData.Bounty.left(e.msLeft())));
                g.renderTooltip(font, tip, java.util.Optional.empty(), mouseX, mouseY);
            }
        }
    }

    /** "key|Fallback" from the server -> translated name. */
    private static String name(String target) {
        int bar = target.indexOf('|');
        if (bar < 0) return target;
        return Component.translatableWithFallback(target.substring(0, bar), target.substring(bar + 1)).getString();
    }

    private String fit(String s, int max) {
        return font.width(s) <= max ? s : font.plainSubstrByWidth(s, max - font.width("...")) + "...";
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderTransparentBackground(g);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
