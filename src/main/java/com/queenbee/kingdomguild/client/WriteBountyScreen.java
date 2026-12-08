package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.bounty.WriteBountyMenu;
import com.queenbee.kingdomguild.network.SignBountyPayload;
import com.queenbee.kingdomguild.bounty.BountyService;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    private Button typeBtn, rankBtn, signBtn, timeBtn, placeBtn, bossBtn;
    private static final int[] ESCORT_MINUTES = {10, 30, 60};
    private static final String[] PLACES = {"overworld", "nether", "end"};
    private int escortTime, escortPlace;
    private boolean escortBoss;
    private static final int OPT_W = 104;
    private List<String> quoteLines = List.of();
    private String problem = "Pick a target and add a reward.";
    private boolean quoted;
    private String lastKey = "";
    private int dirtyTicks = -1;
    private static final int PANEL_W = 150;

    private record Option(String id, String name) {}
    private static List<Option> creatures, items;
    private final List<Option> matches = new ArrayList<>();
    private static final int MAX_MATCHES = 6, ROW_H = 11;

    private static List<Option> creatures() {
        if (creatures == null) {
            creatures = new ArrayList<>();
            for (ResourceLocation id : BuiltInRegistries.ENTITY_TYPE.keySet()) {
                EntityType<?> t = BuiltInRegistries.ENTITY_TYPE.get(id);
                if (BountyService.isCreature(t)) creatures.add(new Option(id.toString(), t.getDescription().getString()));
            }
            creatures.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        }
        return creatures;
    }

    private static List<Option> items() {
        if (items == null) {
            items = new ArrayList<>();
            for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
                Item it = BuiltInRegistries.ITEM.get(id);
                if (it != Items.AIR) items.add(new Option(id.toString(), it.getDescription().getString()));
            }
            items.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        }
        return items;
    }

    private void updateMatches() {
        matches.clear();
        if (target == null) return;
        String q = target.getValue().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty() || type == 2) return;
        List<Option> pool = type == 0 ? creatures() : items();
        // names that start with the text first, then names/ids that contain it
        for (Option o : pool) if (matches.size() < MAX_MATCHES && o.name().toLowerCase(Locale.ROOT).startsWith(q)) matches.add(o);
        for (Option o : pool) {
            if (matches.size() >= MAX_MATCHES) break;
            if (matches.contains(o)) continue;
            if (o.name().toLowerCase(Locale.ROOT).contains(q) || o.id().contains(q.replace(' ', '_'))) matches.add(o);
        }
        if (matches.size() == 1 && matches.get(0).id().equals(target.getValue())) matches.clear();
    }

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
        typeBtn = addRenderableWidget(Button.builder(typeLabel(), b -> { type = (type + 1) % 3; b.setMessage(typeLabel()); updateHint(); target.setValue(""); updateMatches(); updateEscortWidgets(); })
                .bounds(x + 8, y + 18, 78, 18).build());
        rankBtn = addRenderableWidget(Button.builder(rankLabel(), b -> { rank = (rank + 1) % RANKS.length; b.setMessage(rankLabel()); })
                .bounds(x + 90, y + 18, 78, 18).build());
        target = addRenderableWidget(new EditBox(font, x + 8, y + 42, 160, 16, Component.literal("Target")));
        target.setMaxLength(64);
        target.setResponder(v -> updateMatches());
        amount = addRenderableWidget(new EditBox(font, x + 8, y + 64, 50, 16, Component.literal("Amount")));
        amount.setMaxLength(4);
        amount.setFilter(s -> s.isEmpty() || s.matches("\\d+"));
        amount.setValue("10");
        updateHint();
        signBtn = addRenderableWidget(Button.builder(Component.literal("Sign"), b -> sign()).bounds(x + 110, y + 63, 58, 18).build());
        signBtn.active = false;
        int ox = optX() + 6;
        timeBtn = addRenderableWidget(Button.builder(timeLabel(), b -> { escortTime = (escortTime + 1) % ESCORT_MINUTES.length; b.setMessage(timeLabel()); })
                .bounds(ox, y + 20, OPT_W - 12, 18).build());
        placeBtn = addRenderableWidget(Button.builder(placeLabel(), b -> { escortPlace = (escortPlace + 1) % PLACES.length; b.setMessage(placeLabel()); })
                .bounds(ox, y + 42, OPT_W - 12, 18).build());
        bossBtn = addRenderableWidget(Button.builder(bossLabel(), b -> { escortBoss = !escortBoss; b.setMessage(bossLabel()); })
                .bounds(ox, y + 64, OPT_W - 12, 18).build());
        updateEscortWidgets();
        lastKey = "";
    }

    public void setQuote(List<String> lines, String problem) {
        this.quoteLines = lines;
        this.problem = problem;
        this.quoted = true;
        if (signBtn != null) {
            signBtn.active = problem.isEmpty();
            signBtn.setTooltip(problem.isEmpty() ? null : net.minecraft.client.gui.components.Tooltip.create(Component.literal(problem)));
        }
    }

    private int amountValue() {
        if (type == 2) return ESCORT_MINUTES[escortTime];
        try { return Integer.parseInt(amount.getValue()); } catch (NumberFormatException e) { return 0; }
    }

    /** What goes to the server as the target: for escorts "place|boss|what to guard against". */
    private String targetValue() {
        if (type != 2) return target.getValue();
        return PLACES[escortPlace] + "|" + (escortBoss ? "1" : "0") + "|" + target.getValue().replace("|", "/");
    }

    private int optX() { return leftPos - OPT_W - 4; }

    private Component timeLabel() { return Component.literal("Time: " + ESCORT_MINUTES[escortTime] + " min"); }
    private Component placeLabel() {
        String p = PLACES[escortPlace];
        return Component.literal("Place: " + p.substring(0, 1).toUpperCase(Locale.ROOT) + p.substring(1));
    }
    private Component bossLabel() { return Component.literal(escortBoss ? "Boss fight: Yes" : "Boss fight: No"); }

    private void updateEscortWidgets() {
        boolean e = type == 2;
        if (timeBtn != null) { timeBtn.visible = e; placeBtn.visible = e; bossBtn.visible = e; }
        if (amount != null) amount.visible = !e;
        if (target != null) target.setMaxLength(e ? 60 : 64);
    }

    /** What the quote depends on: the fields and the reward slots. */
    private String key() {
        StringBuilder k = new StringBuilder().append(type).append('|').append(targetValue()).append('|').append(amountValue()).append('|').append(RANKS[rank]);
        for (int i = 0; i < WriteBountyMenu.REWARD_SLOTS; i++) {
            var st = menu.getSlot(i).getItem();
            k.append('|').append(BuiltInRegistries.ITEM.getKey(st.getItem())).append('x').append(st.getCount()).append('#').append(st.getComponents().hashCode());
        }
        return k.toString();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (target == null) return;
        String k = key();
        if (!k.equals(lastKey)) { lastKey = k; dirtyTicks = 6; if (signBtn != null) signBtn.active = false; }   // wait for typing to pause
        if (dirtyTicks > 0 && --dirtyTicks == 0)
            PacketDistributor.sendToServer(new com.queenbee.kingdomguild.network.QuoteBountyPayload(type, targetValue(), amountValue(), RANKS[rank]));
    }

    private Component typeLabel() { return Component.literal(type == 0 ? "Type: Hunt" : type == 1 ? "Type: Gather" : "Type: Protect"); }

    private Component rankLabel() { return Component.literal("Rank: " + RANKS[rank]); }

    private void updateHint() {
        target.setHint(Component.literal(type == 0 ? "Creature: type to search (e.g. goblin)" : type == 1 ? "Item: type to search (e.g. iron)"
                : "Guard against: (required) e.g. raid on my base"));
    }

    private void sign() {
        PacketDistributor.sendToServer(new SignBountyPayload(type, targetValue(), amountValue(), RANKS[rank]));
    }

    private boolean showMatches() { return target != null && target.isFocused() && !matches.isEmpty(); }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (showMatches()) {
            int x = leftPos + 8, y = topPos + 59;
            for (int i = 0; i < matches.size(); i++) {
                int ry = y + i * ROW_H;
                if (mx >= x && mx < x + 160 && my >= ry && my < ry + ROW_H) {
                    target.setValue(matches.get(i).id());
                    matches.clear();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (showMatches() && (key == 258 || key == 257)) { // Tab / Enter picks the first suggestion
            target.setValue(matches.get(0).id());
            matches.clear();
            return true;
        }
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
        if (type == 2) {   // escort options panel, left of the paper
            int ox = optX();
            g.fill(ox, y, ox + OPT_W, y + 90, 0xFF2A2018);
            g.fill(ox + 2, y + 2, ox + OPT_W - 2, y + 88, 0xFFEADBB6);
            g.drawString(font, "Protection options", ox + 6, y + 7, 0xFF3C2414, false);
        }
    }

    private static void slot(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
        g.fill(x + 1, y + 1, x + 18, y + 18, 0xFFFFFFFF);
        g.fill(x + 1, y + 1, x + 17, y + 17, 0xFF8B8B8B);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, titleLabelY == 6 ? 8 : titleLabelX, 6, 0xFF3C2414, false);
        if (type != 2) g.drawString(font, "Amount", 62, 68, 0xFF7A5A3C, false);
        g.drawString(font, "Rewards:", 8, 96, 0xFF3C2414, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFF404040, false);
    }

    private void renderQuote(GuiGraphics g) {
        int px = leftPos + imageWidth + 4, py = topPos;
        if (px + PANEL_W > width) { px = leftPos - PANEL_W - 4; }   // narrow window: put it on the left
        if (px < 0) return;
        List<net.minecraft.util.FormattedCharSequence> rows = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (String l : quoteLines) for (var r : font.split(Component.literal(l), PANEL_W - 12)) { rows.add(r); colors.add(0xFF3C2414); }
        String status = !quoted ? "Checking..." : problem.isEmpty() ? "Ready to sign." : problem;
        int statusColor = !quoted ? 0xFF7A5A3C : problem.isEmpty() ? 0xFF2E6B1E : 0xFF9A1E1E;
        List<net.minecraft.util.FormattedCharSequence> st = font.split(Component.literal(status), PANEL_W - 12);
        int h = 20 + rows.size() * 10 + (rows.isEmpty() ? 0 : 6) + st.size() * 10 + 6;
        g.fill(px, py, px + PANEL_W, py + h, 0xFF2A2018);
        g.fill(px + 2, py + 2, px + PANEL_W - 2, py + h - 2, 0xFFEADBB6);
        g.drawString(font, "Guild price check", px + 6, py + 6, 0xFF3C2414, false);
        g.fill(px + 6, py + 16, px + PANEL_W - 6, py + 17, 0xFFB89B6E);
        int y = py + 21;
        for (int i = 0; i < rows.size(); i++) { g.drawString(font, rows.get(i), px + 6, y, colors.get(i), false); y += 10; }
        if (!rows.isEmpty()) y += 6;
        for (var r : st) { g.drawString(font, r, px + 6, y, statusColor, false); y += 10; }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderQuote(g);
        if (showMatches()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            int x = leftPos + 8, y = topPos + 59;
            g.fill(x - 1, y - 1, x + 161, y + matches.size() * ROW_H + 1, 0xFF3C2414);
            for (int i = 0; i < matches.size(); i++) {
                Option o = matches.get(i);
                int ry = y + i * ROW_H;
                boolean hover = mouseX >= x && mouseX < x + 160 && mouseY >= ry && mouseY < ry + ROW_H;
                g.fill(x, ry, x + 160, ry + ROW_H, hover ? 0xFFF7EBC8 : 0xFFEADBB6);
                String ns = o.id().substring(0, o.id().indexOf(':'));
                String label = o.name() + (ns.equals("minecraft") ? "" : "  (" + ns + ")");
                g.drawString(font, font.plainSubstrByWidth(label, 156), x + 2, ry + 2, 0xFF3C2414, false);
            }
            g.pose().popPose();
        } else {
            renderTooltip(g, mouseX, mouseY);
        }
    }
}
