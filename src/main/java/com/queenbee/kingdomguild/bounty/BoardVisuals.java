package com.queenbee.kingdomguild.bounty;

import com.queenbee.kingdomguild.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Shows pinned bounties on the board itself: an invisible, fixed item frame holding a paper note
 * in front of each wall block that has a bounty. Frames are rebuilt whenever the board changes.
 */
public final class BoardVisuals {
    public static final String TAG = "kingdom_guild.board_paper";
    private static final String BOARD_KEY = "kingdom_guild_board";
    private static final Set<UUID> DIRTY = new HashSet<>();

    public static void markDirty(UUID board) { if (board != null) DIRTY.add(board); }

    public static UUID boardOf(ItemFrame frame) {
        return frame.getTags().contains(TAG) && frame.getPersistentData().hasUUID(BOARD_KEY) ? frame.getPersistentData().getUUID(BOARD_KEY) : null;
    }

    /** Slots in reading order: top row first, left to right as seen from the front. */
    public static List<BlockPos> slots(BountyData.Board b, Direction face) {
        List<BlockPos> l = new ArrayList<>();
        for (long p : b.blocks) l.add(BlockPos.of(p));
        Direction right = face.getCounterClockWise();
        l.sort(Comparator.<BlockPos>comparingInt(p -> -p.getY())
                .thenComparingInt(p -> p.getX() * right.getStepX() + p.getZ() * right.getStepZ()));
        return l;
    }

    /** The open side of the wall (works out and saves it for boards made before this was stored). */
    public static Direction face(ServerLevel level, BountyData.Board b) {
        if (b.face != null && !b.face.isEmpty()) {
            Direction d = Direction.byName(b.face);
            if (d != null) return d;
        }
        Direction best = Direction.NORTH;
        int bestOpen = -1;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int open = 0;
            for (long p : b.blocks) if (level.getBlockState(BlockPos.of(p).relative(d)).isAir()) open++;
            if (open > bestOpen) { bestOpen = open; best = d; }
        }
        b.face = best.getName();
        BountyData.get(level.getServer()).setDirty();
        return best;
    }

    public static void tick(MinecraftServer server) {
        if (DIRTY.isEmpty()) return;
        BountyData data = BountyData.get(server);
        for (UUID id : new ArrayList<>(DIRTY)) {
            BountyData.Board b = data.boards.get(id);
            if (b == null) { DIRTY.remove(id); continue; }
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, b.dimension));
            if (level == null || b.blocks.isEmpty()) { DIRTY.remove(id); continue; }
            BlockPos any = BlockPos.of(b.blocks.iterator().next());
            if (!level.isLoaded(any)) continue; // try again once someone is nearby
            refresh(level, b);
            DIRTY.remove(id);
        }
    }

    private static AABB area(BountyData.Board b) {
        AABB box = null;
        for (long p : b.blocks) {
            AABB a = new AABB(BlockPos.of(p));
            box = box == null ? a : box.minmax(a);
        }
        return box == null ? new AABB(0, 0, 0, 0, 0, 0) : box.inflate(1.5);
    }

    /** Removes the board's paper frames (used when the board is removed). */
    public static void clear(ServerLevel level, BountyData.Board b) {
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, area(b), f -> b.id.equals(boardOf(f)))) f.discard();
    }

    public static void refresh(ServerLevel level, BountyData.Board b) {
        clear(level, b);
        BountyData data = BountyData.get(level.getServer());
        Direction face = face(level, b);
        List<BlockPos> slots = slots(b, face);
        boolean[] used = new boolean[slots.size()];
        List<BountyData.Bounty> pinned = data.onBoard(b.id);
        // keep each bounty on the block it already hangs on, give new ones the first free block
        for (BountyData.Bounty bo : pinned) if (bo.slot >= 0 && bo.slot < used.length && !used[bo.slot]) used[bo.slot] = true; else bo.slot = -1;
        for (BountyData.Bounty bo : pinned) {
            if (bo.slot >= 0) continue;
            for (int i = 0; i < used.length; i++) if (!used[i]) { used[i] = true; bo.slot = i; break; }
        }
        data.setDirty();
        for (BountyData.Bounty bo : pinned) {
            if (bo.slot < 0) continue;
            BlockPos wall = slots.get(bo.slot);
            BlockPos at = wall.relative(face);
            if (!level.getBlockState(at).canBeReplaced()) continue; // something is in front of that block
            ItemFrame frame = new ItemFrame(level, at, face);
            frame.setItem(note(bo, bo.slot), false);
            CompoundTag t = frame.saveWithoutId(new CompoundTag());
            t.putBoolean("Fixed", true);
            t.putBoolean("Invisible", true);
            t.putBoolean("Invulnerable", true);
            frame.load(t);
            frame.addTag(TAG);
            frame.getPersistentData().putUUID(BOARD_KEY, b.id);
            level.addFreshEntity(frame);
        }
    }

    public static final int NOTE_DESIGNS = 5;

    /** The paper shown in the frame: its name is the bounty; each bounty gets a random one of the note designs. */
    private static ItemStack note(BountyData.Bounty bo, int slot) {
        ItemStack s = new ItemStack(ModItems.PINNED_BOUNTY.get());
        s.set(DataComponents.CUSTOM_NAME, Component.literal(bo.title() + "  [" + bo.rank + "]").withStyle(st -> st.withItalic(false)));
        CompoundTag d = new CompoundTag();
        // random design per bounty, picked from its id so it stays the same note for as long as it's pinned
        long seed = bo.id == null ? slot : bo.id.getMostSignificantBits() ^ bo.id.getLeastSignificantBits();
        d.putInt("variant", new java.util.Random(seed).nextInt(NOTE_DESIGNS));
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(d));
        return s;
    }

    public static int variantOf(ItemStack s) {
        return s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getInt("variant");
    }

    private BoardVisuals() {}
}
