package com.queenbee.kingdomguild.trial;

import com.queenbee.kingdomguild.KingdomGuild;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class TrialEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, KingdomGuild.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<ShadowEntity>> SHADOW = ENTITIES.register("shadow",
            () -> EntityType.Builder.<ShadowEntity>of(ShadowEntity::new, MobCategory.MONSTER).sized(0.6f, 1.8f).clientTrackingRange(10).build("shadow"));

    public static void attributes(EntityAttributeCreationEvent e) {
        e.put(SHADOW.get(), ShadowEntity.attributes().build());
    }

    private TrialEntities() {}
}
