package com.queenbee.kingdomguild.trial;

import com.queenbee.kingdomguild.KingdomGuild;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * The trial Shadow: a copy of the challenger as they are at the moment the trial starts (skin, gear, stats, energy,
 * current race) that fights the way the guild has watched them fight, using 3 of their current skills.
 */
public class ShadowEntity extends Monster {
    private static final EntityDataAccessor<Optional<UUID>> COPY_OF = SynchedEntityData.defineId(ShadowEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final ResourceLocation POWER = ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "trial_power");

    // ----- brain (server only, not saved: a Shadow never outlives its trial) -----
    CombatRecorder.CombatProfile style = new CombatRecorder.CombatProfile();
    final List<String> skills = new ArrayList<>();
    final List<Integer> modes = new ArrayList<>();
    final List<Long> nextUse = new ArrayList<>();
    ItemStack melee = ItemStack.EMPTY, bow = ItemStack.EMPTY, shield = ItemStack.EMPTY, arrows = new ItemStack(Items.ARROW);
    UUID challenger;
    private boolean topUp = true;

    public ShadowEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 0;
        for (EquipmentSlot s : EquipmentSlot.values()) setDropChance(s, 0f);
    }

    public static AttributeSupplier.Builder attributes() {
        AttributeSupplier.Builder b = Monster.createMonsterAttributes();
        // accept every attribute in the game (Tensura's included) so the player's stats can all be copied
        BuiltInRegistries.ATTRIBUTE.holders().forEach(b::add);
        return b.add(Attributes.MAX_HEALTH, 20).add(Attributes.ATTACK_DAMAGE, 1).add(Attributes.MOVEMENT_SPEED, 0.1)
                .add(Attributes.FOLLOW_RANGE, 64).add(Attributes.ARMOR, 0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(COPY_OF, Optional.empty());
    }

    /** The player this Shadow copies (client uses it for the skin). */
    public Optional<UUID> copyOf() { return entityData.get(COPY_OF); }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new FightLikeThem(this));
    }

    // ---------- copying the player ----------

    public static ShadowEntity copy(ServerLevel level, ServerPlayer p, Vec3 at, double power) {
        ShadowEntity s = TrialEntities.SHADOW.get().create(level);
        if (s == null) return null;
        s.challenger = p.getUUID();
        s.entityData.set(COPY_OF, Optional.of(p.getUUID()));
        s.moveTo(at.x, at.y, at.z, p.getYRot(), 0);
        s.setCustomName(Component.literal(p.getGameProfile().getName() + "'s Shadow").withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));
        s.setCustomNameVisible(true);
        s.style = CombatRecorder.forShadow(com.queenbee.kingdomguild.GuildData.get(p.server).member(p.getUUID()));

        // stats as they are right now (race, level-ups, buffs from skills): base values + every modifier
        for (Holder.Reference<Attribute> h : BuiltInRegistries.ATTRIBUTE.holders().toList()) {
            AttributeInstance from = p.getAttribute(h), to = s.getAttribute(h);
            if (from == null || to == null) continue;
            to.setBaseValue(from.getBaseValue());
            for (AttributeModifier m : from.getModifiers()) {
                try { if (!to.hasModifier(m.id())) to.addTransientModifier(m); } catch (Throwable ignored) {}
            }
        }
        if (power != 1.0) {
            for (Holder<Attribute> a : List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
                AttributeInstance i = s.getAttribute(a);
                if (i != null) i.addPermanentModifier(new AttributeModifier(POWER, power - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
        // gear as it is right now
        // armour as worn; weapons are the strongest sword, bow and shield anywhere in their inventory.
        // never apples, potions, totems or anything else in the hands: that's the challenger's edge
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET})
            s.setItemSlot(slot, p.getItemBySlot(slot).copy());
        List<ItemStack> all = new ArrayList<>(p.getInventory().items);
        all.add(p.getOffhandItem());
        for (ItemStack st : all) {
            if (st.isEmpty() || banned(st)) continue;
            if (st.getItem() instanceof BowItem || st.getItem() instanceof CrossbowItem) { if (score(st) > score(s.bow)) s.bow = st.copyWithCount(1); }
            else if (st.getItem() instanceof ShieldItem) { if (score(st) > score(s.shield)) s.shield = st.copyWithCount(1); }
            else if (meleeDamage(st) > 1.0 && (s.melee.isEmpty() || meleeDamage(st) + score(st) * 0.01 > meleeDamage(s.melee) + score(s.melee) * 0.01)) s.melee = st.copyWithCount(1);
        }
        // arrows: the kind they carry most, but tipped arrows only at level 1 (Poison II -> Poison). No arrows, no bow.
        ItemStack bestArrows = ItemStack.EMPTY;
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        java.util.Map<String, ItemStack> kinds = new java.util.HashMap<>();
        for (ItemStack st : all) {
            if (!(st.getItem() instanceof net.minecraft.world.item.ArrowItem)) continue;
            String k = st.getItem() + "|" + String.valueOf(st.get(DataComponents.POTION_CONTENTS));
            counts.merge(k, st.getCount(), Integer::sum);
            kinds.putIfAbsent(k, st);
        }
        String top = counts.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(null);
        if (top != null) bestArrows = levelOne(kinds.get(top));
        if (bestArrows.isEmpty()) s.bow = ItemStack.EMPTY; else s.arrows = bestArrows;
        boolean startRanged = s.style.rangedShare() >= 0.4 && !s.bow.isEmpty() || s.melee.isEmpty();
        s.setItemSlot(EquipmentSlot.MAINHAND, (startRanged ? s.bow : s.melee).copy());
        s.setItemSlot(EquipmentSlot.OFFHAND, s.shield.copy());
        // energy pool and current race (Tensura / ManasCore), so its skills can be cast the same way
        ShadowSkills.copyStorage("io.github.manasmods.tensura.storage.ep.ExistenceStorage", p, s);
        ShadowSkills.copyStorage("io.github.manasmods.manascore.race.impl.RaceStorage", p, s);

        // 3 of the skills the player has now, chosen from how they've fought in their current race
        Random rng = new Random();
        List<String> learned = ShadowSkills.teach(s, ShadowSkills.pick(p, s.style, 3, rng));
        for (String id : learned) {
            s.skills.add(id);
            s.modes.add(s.style.modeFor(id));
            s.nextUse.add(0L);
        }
        // the player's healing skills, always (not one of the 3), but kept at base mastery and switched on
        List<String> healing = ShadowSkills.teach(s, ShadowSkills.healing(p));
        for (String id : healing) ShadowSkills.toggleOn(s, id);
        s.setHealth(s.getMaxHealth());
        KingdomGuild.LOG.info("Shadow of {} uses {}; heals with {}", p.getGameProfile().getName(),
                learned.isEmpty() ? "no skills" : String.join(", ", learned), healing.isEmpty() ? "no skills" : String.join(", ", healing) + " (base)");
        return s;
    }

    /** Things the Shadow never gets, even in the player's hands: totems, food, potions and other consumables. */
    private static boolean banned(ItemStack st) {
        return st.is(Items.TOTEM_OF_UNDYING) || st.has(DataComponents.FOOD) || st.has(DataComponents.POTION_CONTENTS)
                || st.getUseAnimation() == net.minecraft.world.item.UseAnim.EAT || st.getUseAnimation() == net.minecraft.world.item.UseAnim.DRINK;
    }

    /** A copy of the arrow with any potion knocked down to level 1 (strong_/long_ versions become the base potion). */
    static ItemStack levelOne(ItemStack arrow) {
        ItemStack out = arrow.copyWithCount(1);
        PotionContents pc = out.get(DataComponents.POTION_CONTENTS);
        if (pc == null) return out;
        Optional<Holder<net.minecraft.world.item.alchemy.Potion>> potion = pc.potion();
        if (potion.isPresent()) {
            ResourceLocation id = potion.get().unwrapKey().map(net.minecraft.resources.ResourceKey::location).orElse(null);
            if (id != null) {
                String path = id.getPath().replaceFirst("^(strong|long)_", "");
                Optional<Holder.Reference<net.minecraft.world.item.alchemy.Potion>> base =
                        BuiltInRegistries.POTION.getHolder(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), path));
                if (base.isPresent()) potion = Optional.of(base.get());
            }
        }
        List<MobEffectInstance> custom = new ArrayList<>();
        for (MobEffectInstance e : pc.customEffects())
            custom.add(new MobEffectInstance(e.getEffect(), e.getDuration(), 0, e.isAmbient(), e.isVisible(), e.showIcon()));
        out.set(DataComponents.POTION_CONTENTS, new PotionContents(potion, pc.customColor(), custom));
        return out;
    }

    /** Main-hand attack damage the item gives. */
    static double meleeDamage(ItemStack st) {
        double[] d = {0};
        st.getAttributeModifiers().forEach(EquipmentSlot.MAINHAND, (attr, mod) -> {
            if (attr.is(Attributes.ATTACK_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) d[0] += mod.amount();
        });
        if (d[0] == 0) {   // items that keep their stats in the old default place
            st.getItem().getDefaultAttributeModifiers(st).forEach(EquipmentSlot.MAINHAND, (attr, mod) -> {
                if (attr.is(Attributes.ATTACK_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE) d[0] += mod.amount();
            });
        }
        return d[0] + score(st) * 0.5;
    }

    /** Rough "tier" for bows/shields and tie-breaks: total enchantment levels plus durability. */
    static double score(ItemStack st) {
        if (st.isEmpty()) return -1;
        int ench = 0;
        for (var e : st.getEnchantments().entrySet()) ench += e.getIntValue();
        return ench + st.getMaxDamage() / 1000.0;
    }

    public List<String> skillIds() { return skills; }

    // ---------- life ----------

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide()) {   // shadowy smoke trailing off it
            for (int i = 0; i < 2; i++) {
                level().addParticle(i == 0 ? net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE : net.minecraft.core.particles.ParticleTypes.SQUID_INK,
                        getRandomX(0.6), getRandomY(), getRandomZ(0.6), 0, 0.02, 0);
            }
            if (getRandom().nextInt(4) == 0)
                level().addParticle(net.minecraft.core.particles.ParticleTypes.PORTAL, getRandomX(0.5), getRandomY() - 0.25, getRandomZ(0.5), 0, 0, 0);
        }
        if (topUp && tickCount > 2 && !level().isClientSide()) { setHealth(getMaxHealth()); topUp = false; }   // after gear bonuses apply
    }

    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override protected boolean shouldDropLoot() { return false; }
    @Override public boolean shouldDropExperience() { return false; }
    @Override protected void dropCustomDeathLoot(ServerLevel level, DamageSource src, boolean byPlayer) {}
    @Override public void addAdditionalSaveData(CompoundTag t) { super.addAdditionalSaveData(t); }

    LivingEntity foe() {
        if (challenger != null && level() instanceof ServerLevel sl) {
            if (sl.getEntity(challenger) instanceof LivingEntity le && le.isAlive()) return le;
        }
        return getTarget();
    }

    boolean holdsRanged() {
        ItemStack m = getMainHandItem();
        return m.getItem() instanceof BowItem || m.getItem() instanceof CrossbowItem;
    }

    void shootAt(LivingEntity t) {
        ItemStack weapon = getMainHandItem();
        AbstractArrow arrow = ProjectileUtil.getMobArrow(this, arrows.copy(), 1.0f, weapon);
        double dx = t.getX() - getX(), dy = t.getY(0.3333) - arrow.getY(), dz = t.getZ() - getZ();
        arrow.shoot(dx, dy + Math.sqrt(dx * dx + dz * dz) * 0.2, dz, 2.2f, 4f);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        playSound(SoundEvents.ARROW_SHOOT, 1f, 1f / (getRandom().nextFloat() * 0.4f + 0.8f));
        level().addFreshEntity(arrow);
        swing(InteractionHand.MAIN_HAND);
    }

    /** The brain: keeps the challenger's usual distance, moves like them, uses its 3 skills when they would. */
    static class FightLikeThem extends Goal {
        private final ShadowEntity s;
        private int attackCooldown, strafeTicks, strafeDir = 1, shieldTicks, switchCooldown, lungeCooldown = 40;
        private String held; private int heldMode, heldTicks;

        FightLikeThem(ShadowEntity s) { this.s = s; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

        @Override public boolean canUse() { return s.foe() != null; }
        private long globalSkillReady;

        @Override public void start() {
            s.setAggressive(true);
            // no nuke on the first second: skills come online one by one after a short opening
            long now = s.level().getGameTime();
            for (int i = 0; i < s.nextUse.size(); i++) s.nextUse.set(i, Math.max(s.nextUse.get(i), now + 80 + i * 50L + s.getRandom().nextInt(40)));
            globalSkillReady = now + 80;
        }
        @Override public boolean canContinueToUse() { return s.foe() != null; }
        @Override public boolean requiresUpdateEveryTick() { return true; }

        @Override public void stop() {
            if (held != null) { ShadowSkills.release(s, held, heldMode); held = null; }
            s.getNavigation().stop();
        }

        @Override
        public void tick() {
            LivingEntity t = s.foe();
            if (t == null) return;
            if (s.getTarget() != t) s.setTarget(t);
            CombatRecorder.CombatProfile f = s.style;
            double dist = s.distanceTo(t);
            double hp = s.getHealth() / s.getMaxHealth();
            s.getLookControl().setLookAt(t, 30f, 30f);
            if (attackCooldown > 0) attackCooldown--;
            if (switchCooldown > 0) switchCooldown--;
            if (shieldTicks > 0 && --shieldTicks == 0) s.stopUsingItem();

            // a held skill keeps going until its time is up, like a held key
            if (held != null) {
                heldTicks--;
                faceNow(t);
                if (heldTicks <= 0) { ShadowSkills.release(s, held, heldMode); held = null; }
                return;
            }

            // swap between their best sword and best bow the way they do (far = bow if they shoot, close = sword)
            if (switchCooldown == 0 && !s.bow.isEmpty() && !s.melee.isEmpty() && f.rangedShare() > 0.15) {
                boolean wantBow = dist > 8 && f.rangedShare() >= 0.25;
                boolean hasBow = s.holdsRanged();
                if (wantBow != hasBow) { s.setItemSlot(EquipmentSlot.MAINHAND, (wantBow ? s.bow : s.melee).copy()); switchCooldown = 40; }
            }
            // raise the shield when hit at about the rate they block
            if (!s.shield.isEmpty() && shieldTicks == 0 && !s.isUsingItem() && dist < 5 && attackCooldown > 4
                    && s.getRandom().nextDouble() < f.blockShare() * 0.15) {
                s.startUsingItem(InteractionHand.OFF_HAND);
                shieldTicks = 10 + s.getRandom().nextInt(20);
            }

            // skills: used at the range, health and pace the player used them
            long now = s.level().getGameTime();
            for (int i = 0; i < s.skills.size() && now >= globalSkillReady; i++) {
                if (now < s.nextUse.get(i)) continue;
                String id = s.skills.get(i);
                int mode = s.modes.get(i);
                CombatRecorder.CombatProfile.SkillUse u = f.skills.get(id);
                double wantDist = u == null ? -1 : u.avgDistance();
                double wantHp = u == null ? 1 : u.avgHealth();
                // aggressive: fires an attack skill whenever it's off cooldown and the target is in sight,
                // leaning toward the range the player used it at
                boolean rangeOk = dist <= 20 && (wantDist < 0 || Math.abs(dist - wantDist) <= Math.max(5, wantDist * 0.75));
                if (!rangeOk || !s.getSensing().hasLineOfSight(t) || !ShadowSkills.ready(s, id, mode)) continue;
                faceNow(t);
                if (ShadowSkills.press(s, id, mode)) {
                    double gap = u == null ? 8 : u.avgGapSeconds();
                    s.nextUse.set(i, now + (long) (Math.min(8, Math.max(4, gap)) * 20 * (0.8 + s.getRandom().nextDouble() * 0.4)));
                    globalSkillReady = now + 60;   // at most one skill every 3 seconds
                    int max = ShadowSkills.maxHeld(s, id);
                    if (max > 0) { held = id; heldMode = mode; heldTicks = Math.min(max, 15 + s.getRandom().nextInt(25)); }
                    return;
                } else {
                    s.nextUse.set(i, now + 40);
                }
            }

            // heavy aggro: never backs off, always runs you down
            boolean ranged = s.holdsRanged() && (f.rangedShare() >= 0.25 || s.melee.isEmpty());
            if (ranged) {
                double want = Math.max(6, Math.min(f.preferredDistance(), 12));
                if (dist > want + 1) s.getNavigation().moveTo(t, 1.4);
                else if (strafeTicks > 0) { strafeTicks--; s.getMoveControl().strafe(0f, 0.6f * strafeDir); }
                else { s.getNavigation().stop(); strafeTicks = 20 + s.getRandom().nextInt(20); strafeDir = s.getRandom().nextBoolean() ? 1 : -1; }
            } else {
                if (dist > 1.6) s.getNavigation().moveTo(t, 1.5);   // full sprint, every tick
                else s.getNavigation().stop();
                // lunge at you from mid range
                if (lungeCooldown > 0) lungeCooldown--;
                if (lungeCooldown == 0 && s.onGround() && dist > 3.5 && dist < 9 && s.getSensing().hasLineOfSight(t)) {
                    Vec3 dir = t.position().subtract(s.position()).normalize();
                    s.setDeltaMovement(dir.x * 0.9, 0.42, dir.z * 0.9);
                    s.hasImpulse = true;
                    lungeCooldown = 50 + s.getRandom().nextInt(30);
                }
                // a little side-step at your face if that's how they fight
                if (dist < 3 && strafeTicks == 0 && s.getRandom().nextDouble() < f.strafeShare() * 0.1) { strafeTicks = 8; strafeDir = s.getRandom().nextBoolean() ? 1 : -1; }
                if (strafeTicks > 0) { strafeTicks--; s.getMoveControl().strafe(0.4f, 0.5f * strafeDir); }
            }

            // attacks
            if (ranged) {
                if (attackCooldown == 0 && dist <= 24 && s.getSensing().hasLineOfSight(t)) { s.shootAt(t); attackCooldown = 25; }
                return;
            }
            double reach = 3.0;   // same reach as a player
            if (dist <= reach + 1.5 && s.onGround() && attackCooldown <= 4 && s.getRandom().nextDouble() < f.critShare() * 0.5) s.getJumpControl().jump();   // jump crits
            if (dist <= reach && attackCooldown == 0 && s.getSensing().hasLineOfSight(t)) {
                if (s.isUsingItem()) { s.stopUsingItem(); shieldTicks = 0; }
                s.swing(InteractionHand.MAIN_HAND);
                s.doHurtTarget(t);
                double speed = s.getAttributeValue(Attributes.ATTACK_SPEED);
                attackCooldown = (int) Math.max(6, 20 / Math.max(0.5, speed));
            }
        }

        private void faceNow(LivingEntity t) {
            Vec3 d = t.getEyePosition().subtract(s.getEyePosition());
            float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90);
            float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
            s.setYRot(yaw); s.setYHeadRot(yaw); s.yBodyRot = yaw; s.setXRot(pitch);
        }
    }
}
