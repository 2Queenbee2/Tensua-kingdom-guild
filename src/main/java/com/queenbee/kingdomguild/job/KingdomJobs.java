package com.queenbee.kingdomguild.job;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.queenbee.kingdomguild.GuildConfig;
import com.queenbee.kingdomguild.KingdomGuild;
import com.queenbee.kingdomguild.KingdomsBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Kingdom jobs (/job), moved here from the old owa_kingdoms.js KubeJS script.
 * Kingdom members take one job at a time; doing its work earns job XP, coins and a small perk that grows with level.
 */
public final class KingdomJobs {
    private static final ResourceLocation PERK = ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "kingdom_job");
    private static final TagKey<Block> ORES = TagKey.create(Registries.BLOCK, ResourceLocation.parse("c:ores"));
    private static int tick;

    private static GuildConfig.Jobs cfg() { return GuildConfig.jobs; }
    private static GuildConfig.Jobs.Job def(String id) { return id == null ? null : cfg().jobs.get(id); }

    private static String fmt(long ms) {
        long m = Math.max(1, (long) Math.ceil(ms / 60000.0)), h = m / 60;
        return h > 0 ? h + "h " + (m % 60) + "m" : m + "m";
    }

    private static int levelOf(long xp) { return (int) Math.min(cfg().maxLevel, 1 + Math.floor(Math.sqrt(xp / 100.0))); }

    private static void tell(ServerPlayer p, String msg) { p.sendSystemMessage(Component.literal(msg)); }

    // ---------- job state ----------

    /** Ends the job when its time is up; true if it just ended. */
    private static boolean expire(ServerPlayer p) {
        JobData d = JobData.get(p.server);
        JobData.Worker w = d.worker(p.getUUID());
        GuildConfig.Jobs.Job j = def(w.job);
        if (j == null) return false;
        if (w.start <= 0) { w.start = System.currentTimeMillis(); d.setDirty(); return false; }
        if (System.currentTimeMillis() - w.start < cfg().jobHours * 3_600_000L) return false;
        w.locks.put(w.job, System.currentTimeMillis() + cfg().cooldownHours * 3_600_000L);
        w.job = "";
        d.setDirty();
        perks(p);
        tell(p, "Your " + j.label + " job has ended after " + cfg().jobHours + " hours. You can pick another job now, or take " + j.label + " again in " + cfg().cooldownHours + " hours.");
        return true;
    }

    private static void perks(ServerPlayer p) {
        JobData.Worker w = JobData.get(p.server).worker(p.getUUID());
        boolean inKingdom = KingdomsBridge.of(p.getUUID()).isPresent();
        // clear every job's perk, then apply the current one (several jobs may share an attribute)
        for (GuildConfig.Jobs.Job j : cfg().jobs.values()) {
            AttributeInstance inst = attr(p, j.attr);
            if (inst != null && inst.getModifier(PERK) != null) inst.removeModifier(PERK);
        }
        GuildConfig.Jobs.Job j = def(w.job);
        if (j == null || !inKingdom || !cfg().enabled) return;
        double amount = j.perLevel * (levelOf(w.xp.getOrDefault(w.job, 0L)) - 1);
        AttributeInstance inst = attr(p, j.attr);
        if (inst != null && amount != 0) inst.addOrUpdateTransientModifier(new AttributeModifier(PERK, amount, AttributeModifier.Operation.ADD_VALUE));
    }

    private static AttributeInstance attr(ServerPlayer p, String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id == null ? "" : id);
        if (rl == null) return null;
        Optional<Holder.Reference<Attribute>> h = BuiltInRegistries.ATTRIBUTE.getHolder(rl);
        return h.map(p::getAttribute).orElse(null);
    }

    private static void earn(ServerPlayer p, String jobId) {
        if (!cfg().enabled) return;
        JobData d = JobData.get(p.server);
        JobData.Worker w = d.worker(p.getUUID());
        GuildConfig.Jobs.Job j = def(jobId);
        if (j == null || !jobId.equals(w.job) || KingdomsBridge.of(p.getUUID()).isEmpty()) return;
        if (expire(p)) return;
        String today = LocalDate.now(ZoneOffset.UTC).toString();
        if (!today.equals(w.day)) { w.day = today; w.dayUsed = 0; }
        if (w.dayUsed >= cfg().dailyXpCap) return;
        long gain = Math.min(j.xp, cfg().dailyXpCap - w.dayUsed);
        w.dayUsed += gain;
        int before = levelOf(w.xp.getOrDefault(jobId, 0L));
        w.xp.merge(jobId, gain, Long::sum);
        w.pending += Math.round(gain * j.pay * 100);
        d.setDirty();
        int after = levelOf(w.xp.get(jobId));
        if (after > before) { tell(p, "Your " + j.label + " job reached level " + after + "!"); perks(p); }
    }

    private static void payout(ServerPlayer p) {
        JobData d = JobData.get(p.server);
        JobData.Worker w = d.worker(p.getUUID());
        long unit = cfg().xpPerBronze * 100L;
        long n = unit <= 0 ? 0 : w.pending / unit;
        if (n <= 0) return;
        Optional<KingdomsBridge.KingdomInfo> k = KingdomsBridge.of(p.getUUID());
        if (k.isEmpty()) { w.pending = 0; d.setDirty(); return; }
        if (cfg().payFromVault) {
            long have = KingdomsBridge.vaultBronze(k.get().id());
            if (have <= 0) {
                if (!w.warned) { tell(p, "Your kingdom vault has no coins, so your job paid nothing. Your XP still counts."); w.warned = true; d.setDirty(); }
                return;
            }
            n = Math.min(n, have);
            if (!KingdomsBridge.vaultTake(p.server, k.get().id(), n)) return;
            w.warned = false;
        }
        w.pending -= n * unit;
        d.setDirty();
        Item coin = BuiltInRegistries.ITEM.get(ResourceLocation.parse(cfg().coin));
        long left = n;
        while (left > 0) {
            int c = (int) Math.min(left, coin.getDefaultMaxStackSize());
            ItemStack st = new ItemStack(coin, c);
            if (!p.getInventory().add(st)) p.drop(st, false);
            left -= c;
        }
        tell(p, "Job pay: " + n + " " + coin.getDescription().getString() + (cfg().payFromVault ? " from the kingdom vault." : "."));
    }

    /** No kingdom = no job. */
    private static void enforce(ServerPlayer p) {
        expire(p);
        JobData d = JobData.get(p.server);
        JobData.Worker w = d.worker(p.getUUID());
        if (!w.job.isEmpty() && KingdomsBridge.of(p.getUUID()).isEmpty()) {
            w.job = "";
            w.pending = 0;
            d.setDirty();
            tell(p, "You are not in a kingdom, so you no longer have a job. Join a kingdom to take one again.");
        }
    }

    private static String jobOf(Player p) {
        if (!(p instanceof ServerPlayer sp)) return "";
        JobData.Worker w = JobData.get(sp.server).workers.get(sp.getUUID());
        return w == null ? "" : w.job;
    }

    // ---------- XP sources ----------

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p)) return;
        String job = jobOf(p);
        if (job.isEmpty()) return;
        BlockState st = e.getState();
        if (job.equals("miner") && st.is(ORES)) earn(p, "miner");
        else if (job.equals("lumberjack") && st.is(BlockTags.LOGS)) earn(p, "lumberjack");
        else if (job.equals("farmer") && st.getBlock() instanceof CropBlock crop && crop.isMaxAge(st)) earn(p, "farmer");
    }

    private static boolean guardCounts(LivingEntity v) {
        if (v instanceof Player) return false;
        if (v instanceof Enemy || v.getType().getCategory() == MobCategory.MONSTER) return true;
        if (!(v instanceof Mob)) return false;
        if (v instanceof Animal || v instanceof AbstractVillager) return false;
        if (v instanceof TamableAnimal t && t.isTame()) return false;
        return v.getMaxHealth() >= cfg().bossHealth;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide()) return;
        if (e.getSource().getEntity() instanceof ServerPlayer p && "guard".equals(jobOf(p)) && guardCounts(e.getEntity())) earn(p, "guard");
    }

    @SubscribeEvent
    public static void onDrops(LivingDropsEvent e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || !"hunter".equals(jobOf(p))) return;
        LivingEntity v = e.getEntity();
        if (v instanceof Player || v instanceof AbstractVillager) return;
        if (v instanceof TamableAnimal t && t.isTame()) return;
        for (ItemEntity ie : e.getDrops()) if (ie.getItem().get(DataComponents.FOOD) != null) { earn(p, "hunter"); return; }
    }

    @SubscribeEvent
    public static void onFish(ItemFishedEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && "fisher".equals(jobOf(p))) earn(p, "fisher");
    }

    // ---------- upkeep ----------

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !cfg().enabled) return;
        enforce(p);
        perks(p);
        if (KingdomsBridge.of(p.getUUID()).isPresent() && jobOf(p).isEmpty())
            tell(p, "Your kingdom has jobs that pay coins. Type /job to pick one.");
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post e) {
        if (!cfg().enabled || ++tick % Math.max(20, cfg().payEverySeconds * 20) != 0) return;
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) {
            try { enforce(p); payout(p); perks(p); } catch (Throwable t) { KingdomGuild.LOG.warn("Job tick for {}: {}", p.getGameProfile().getName(), t.toString()); }
        }
    }

    // ---------- moving progress over from the old KubeJS script ----------

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent e) {
        MinecraftServer server = e.getServer();
        JobData d = JobData.get(server);
        if (d.migrated) return;
        d.migrated = true;
        d.setDirty();
        Path file = server.getWorldPath(LevelResource.ROOT).resolve("kubejs_persistent_data.nbt");
        if (!Files.exists(file)) return;
        try {
            CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            int moved = migrate(root, d);
            if (moved > 0) KingdomGuild.LOG.info("Moved kingdom job progress for {} player(s) from the old KubeJS script", moved);
        } catch (Exception ex) {
            KingdomGuild.LOG.warn("Couldn't read old KubeJS job data: {}", ex.toString());
        }
    }

    private static int migrate(CompoundTag tag, JobData d) {
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (String key : tag.getAllKeys()) {
            Tag v = tag.get(key);
            if (v instanceof CompoundTag c) { migrate(c, d); continue; }
            if (!key.startsWith("owa_j")) continue;
            try {
                if (key.startsWith("owa_job_") && key.length() == 8 + 36) {
                    UUID u = UUID.fromString(key.substring(8)); d.worker(u).job = tag.getString(key); seen.add(u);
                } else if (key.startsWith("owa_jstart_")) {
                    UUID u = UUID.fromString(key.substring(11)); d.worker(u).start = tag.getLong(key); seen.add(u);
                } else if (key.startsWith("owa_jpend_")) {
                    UUID u = UUID.fromString(key.substring(10)); d.worker(u).pending = tag.getLong(key); seen.add(u);
                } else if (key.startsWith("owa_jxp_")) {
                    UUID u = UUID.fromString(key.substring(8, 44)); d.worker(u).xp.put(key.substring(45), tag.getLong(key)); seen.add(u);
                } else if (key.startsWith("owa_jlock_")) {
                    UUID u = UUID.fromString(key.substring(10, 46)); d.worker(u).locks.put(key.substring(47), tag.getLong(key)); seen.add(u);
                } else if (key.startsWith("owa_jday_") && key.endsWith("_d")) {
                    UUID u = UUID.fromString(key.substring(9, 45)); d.worker(u).day = tag.getString(key);
                } else if (key.startsWith("owa_jday_") && key.length() == 9 + 36) {
                    UUID u = UUID.fromString(key.substring(9)); d.worker(u).dayUsed = tag.getLong(key);
                }
            } catch (Exception ignored) {}
        }
        return seen.size();
    }

    // ---------- /job ----------

    public static void register(CommandDispatcher<CommandSourceStack> disp) {
        disp.register(Commands.literal("job")
                .executes(KingdomJobs::list)
                .then(Commands.literal("list").executes(KingdomJobs::list))
                .then(Commands.literal("info").executes(KingdomJobs::info))
                .then(Commands.literal("quit").executes(KingdomJobs::quit))
                .then(Commands.literal("join").then(Commands.argument("job", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(cfg().jobs.keySet(), b)).executes(KingdomJobs::join)))
                .then(Commands.literal("assign").then(Commands.argument("player", StringArgumentType.word())
                        .then(Commands.argument("job", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(cfg().jobs.keySet(), b)).executes(KingdomJobs::assign))))
                .then(Commands.literal("remove").then(Commands.argument("player", StringArgumentType.word()).executes(KingdomJobs::remove))));
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent e) { register(e.getDispatcher()); }

    private static MutableComponent button(String text, String cmd, String hint, ChatFormatting color) {
        return Component.literal(text).withStyle(s -> s.withColor(color).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hint))));
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        ServerPlayer p = c.getSource().getPlayer();
        if (p == null) return 0;
        String current = jobOf(p);
        tell(p, "Kingdom jobs. Click [Take job] to start one. A job lasts " + cfg().jobHours + " hours, then you cannot retake the same job for "
                + cfg().cooldownHours + " hours (you can pick a different one):");
        for (Map.Entry<String, GuildConfig.Jobs.Job> en : cfg().jobs.entrySet()) {
            MutableComponent line = Component.literal(" " + en.getValue().label + " - " + en.getValue().desc + " ");
            line.append(en.getKey().equals(current) ? Component.literal("(your job)").withStyle(ChatFormatting.GOLD)
                    : button("[Take job]", "/job join " + en.getKey(), "Become a " + en.getValue().label, ChatFormatting.GREEN));
            p.sendSystemMessage(line);
            p.sendSystemMessage(Component.literal("   Counts: " + en.getValue().counts).withStyle(ChatFormatting.GRAY));
        }
        p.sendSystemMessage(Component.literal(" ").append(button("[My job]", "/job info", "Show your job, level and XP", ChatFormatting.AQUA))
                .append("  ").append(button("[Quit job]", "/job quit", "Leave your current job", ChatFormatting.RED)));
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> c) {
        ServerPlayer p = c.getSource().getPlayer();
        if (p == null) return 0;
        JobData.Worker w = JobData.get(p.server).worker(p.getUUID());
        GuildConfig.Jobs.Job j = def(w.job);
        if (j == null) { tell(p, "You have no job. Type /job list and click one, or ask a king or lord."); return 1; }
        long xp = w.xp.getOrDefault(w.job, 0L);
        int lvl = levelOf(xp);
        tell(p, j.label + " - level " + lvl + " (" + xp + " XP)");
        long left = w.start + cfg().jobHours * 3_600_000L - System.currentTimeMillis();
        if (left > 0) tell(p, "This job ends in " + fmt(left) + ".");
        if (lvl < cfg().maxLevel) tell(p, "Next level at " + ((long) lvl * lvl * 100) + " XP.");
        return 1;
    }

    private static int join(CommandContext<CommandSourceStack> c) {
        ServerPlayer p = c.getSource().getPlayer();
        if (p == null) return 0;
        if (KingdomsBridge.of(p.getUUID()).isEmpty()) { tell(p, "You need to be in a kingdom to take a job."); return 0; }
        String job = StringArgumentType.getString(c, "job").toLowerCase(java.util.Locale.ROOT);
        GuildConfig.Jobs.Job j = def(job);
        if (j == null) { tell(p, "Unknown job. Use /job list."); return 0; }
        JobData d = JobData.get(p.server);
        JobData.Worker w = d.worker(p.getUUID());
        if (def(w.job) != null) { tell(p, "You already have a job (" + def(w.job).label + "). Use /job quit first."); return 0; }
        long lock = w.locks.getOrDefault(job, 0L) - System.currentTimeMillis();
        if (lock > 0 && !c.getSource().hasPermission(2)) { tell(p, "You cannot take " + j.label + " again for " + fmt(lock) + ". You can pick a different job now."); return 0; }
        w.job = job;
        w.start = System.currentTimeMillis();
        d.setDirty();
        perks(p);
        tell(p, "You are now a " + j.label + ". " + j.desc + " It lasts " + cfg().jobHours + " hours.");
        return 1;
    }

    private static boolean canAssign(KingdomsBridge.KingdomInfo k) {
        return cfg().assignRanks.stream().anyMatch(r -> r.equalsIgnoreCase(k.rank()));
    }

    private static int assign(CommandContext<CommandSourceStack> c) {
        ServerPlayer p = c.getSource().getPlayer();
        if (p == null) return 0;
        Optional<KingdomsBridge.KingdomInfo> k = KingdomsBridge.of(p.getUUID());
        if (k.isEmpty()) { tell(p, "You are not in a kingdom."); return 0; }
        if (!canAssign(k.get())) { tell(p, "Only the king or a lord can assign jobs."); return 0; }
        String job = StringArgumentType.getString(c, "job").toLowerCase(java.util.Locale.ROOT);
        GuildConfig.Jobs.Job j = def(job);
        if (j == null) { tell(p, "Unknown job. Use /job list."); return 0; }
        Object[] m = KingdomsBridge.memberByName(k.get().id(), StringArgumentType.getString(c, "player"));
        if (m == null) { tell(p, "That player is not in your kingdom."); return 0; }
        UUID id = (UUID) m[0];
        JobData d = JobData.get(p.server);
        JobData.Worker w = d.worker(id);
        if (def(w.job) != null) { tell(p, m[1] + " already has a job (" + def(w.job).label + "). Use /job remove " + m[1] + " first, or they can /job quit."); return 0; }
        w.job = job;
        w.start = System.currentTimeMillis();
        d.setDirty();
        ServerPlayer t = p.server.getPlayerList().getPlayer(id);
        if (t != null) { perks(t); tell(t, "You were made a " + j.label + ". " + j.desc); }
        tell(p, m[1] + " is now a " + j.label + ".");
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> c) {
        ServerPlayer p = c.getSource().getPlayer();
        if (p == null) return 0;
        Optional<KingdomsBridge.KingdomInfo> k = KingdomsBridge.of(p.getUUID());
        if (k.isEmpty()) { tell(p, "You are not in a kingdom."); return 0; }
        if (!canAssign(k.get())) { tell(p, "Only the king or a lord can do that."); return 0; }
        Object[] m = KingdomsBridge.memberByName(k.get().id(), StringArgumentType.getString(c, "player"));
        if (m == null) { tell(p, "That player is not in your kingdom."); return 0; }
        JobData d = JobData.get(p.server);
        d.worker((UUID) m[0]).job = "";
        d.setDirty();
        ServerPlayer t = p.server.getPlayerList().getPlayer((UUID) m[0]);
        if (t != null) perks(t);
        tell(p, m[1] + " no longer has a job.");
        return 1;
    }

    private static int quit(CommandContext<CommandSourceStack> c) {
        ServerPlayer p = c.getSource().getPlayer();
        if (p == null) return 0;
        JobData d = JobData.get(p.server);
        JobData.Worker w = d.worker(p.getUUID());
        GuildConfig.Jobs.Job had = def(w.job);
        if (had != null && !c.getSource().hasPermission(2)) w.locks.put(w.job, System.currentTimeMillis() + cfg().cooldownHours * 3_600_000L);
        w.job = "";
        d.setDirty();
        perks(p);
        tell(p, "You left your job. Your XP is kept." + (had != null ? " You can take another job now, or " + had.label + " again in " + cfg().cooldownHours + " hours." : ""));
        return 1;
    }

    private KingdomJobs() {}
}
