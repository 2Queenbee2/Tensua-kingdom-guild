package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.KingdomGuild;
import com.queenbee.kingdomguild.ModItems;
import com.queenbee.kingdomguild.item.GuildCardItem;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = KingdomGuild.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent e) {
        // Card texture follows the rank: predicate = rank index / 10 (F=0.0 ... SSS=0.8)
        e.enqueueWork(() -> ItemProperties.register(ModItems.GUILD_CARD.get(),
                ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "rank"),
                (stack, level, entity, seed) -> GuildCardItem.rankIndex(stack) / 10f));
        e.enqueueWork(() -> ItemProperties.register(ModItems.BOUNTY_PAPER.get(),
                ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "paper"),
                (stack, level, entity, seed) -> com.queenbee.kingdomguild.item.BountyPaperItem.modelState(stack)));
        e.enqueueWork(() -> ItemProperties.register(ModItems.PINNED_BOUNTY.get(),
                ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "variant"),
                (stack, level, entity, seed) -> com.queenbee.kingdomguild.bounty.BoardVisuals.variantOf(stack) / 10f));
    }

    @SubscribeEvent
    public static void onMenuScreens(net.neoforged.neoforge.client.event.RegisterMenuScreensEvent e) {
        e.register(com.queenbee.kingdomguild.ModMenus.WRITE_BOUNTY.get(), WriteBountyScreen::new);
    }

    @SubscribeEvent
    public static void onRenderers(net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(com.queenbee.kingdomguild.trial.TrialEntities.SHADOW.get(), ShadowRenderer::new);
    }

    private ClientSetup() {}
}
