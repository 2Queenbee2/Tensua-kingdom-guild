package com.queenbee.kingdomguild;

import com.queenbee.kingdomguild.network.GuildNetwork;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(KingdomGuild.MODID)
public class KingdomGuild {
    public static final String MODID = "kingdom_guild";
    public static final Logger LOG = LoggerFactory.getLogger("KingdomGuild");

    public KingdomGuild(IEventBus modBus, ModContainer container) {
        ModItems.ITEMS.register(modBus);
        ModMenus.MENUS.register(modBus);
        com.queenbee.kingdomguild.trial.TrialEntities.ENTITIES.register(modBus);
        modBus.addListener(com.queenbee.kingdomguild.trial.TrialEntities::attributes);
        modBus.addListener(GuildNetwork::register);
        modBus.addListener(KingdomGuild::creativeTabs);

        GuildConfig.load();
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent e) -> { GuildConfig.load(); PartyChest.clear(); com.queenbee.kingdomguild.bounty.BountyChest.clear(); TrialService.clear(); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> { PartyChest.clear(); com.queenbee.kingdomguild.bounty.BountyChest.clear(); TrialService.clear(); });
        NeoForge.EVENT_BUS.addListener(GuildCommands::register);
        NeoForge.EVENT_BUS.addListener(GuildPermissions::register);
        NeoForge.EVENT_BUS.addListener(PartyCommands::register);
        NeoForge.EVENT_BUS.addListener(BoardCommands::register);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> com.queenbee.kingdomguild.bounty.EscortService.register(e.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> { if (net.neoforged.fml.ModList.get().isLoaded("tensura_kingdoms")) KingdomKick.register(e.getDispatcher()); });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.RegisterCommandsEvent e) -> e.getDispatcher().register(
                net.minecraft.commands.Commands.literal("bounty").then(net.minecraft.commands.Commands.literal("chest").executes(c -> {
                    com.queenbee.kingdomguild.bounty.BountyChest.open(c.getSource().getPlayerOrException());
                    return 1;
                }))));
        NeoForge.EVENT_BUS.register(PartyBossShare.class);
        NeoForge.EVENT_BUS.register(KingdomKickFix.class);
        NeoForge.EVENT_BUS.register(KingdomRepair.class);
        NeoForge.EVENT_BUS.register(GuildEvents.class);
        NeoForge.EVENT_BUS.register(com.queenbee.kingdomguild.trial.CombatRecorder.class);
        NeoForge.EVENT_BUS.register(com.queenbee.kingdomguild.trial.TrialRules.class);
        NeoForge.EVENT_BUS.register(com.queenbee.kingdomguild.trial.TrialKeep.class);
        NeoForge.EVENT_BUS.register(KingdomWatch.class);
        NeoForge.EVENT_BUS.register(com.queenbee.kingdomguild.job.KingdomJobs.class);
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) -> e.enqueueWork(() -> { com.queenbee.kingdomguild.trial.CombatRecorder.hookSkills(); com.queenbee.kingdomguild.trial.TrialRules.hookSkills(); }));
        NeoForge.EVENT_BUS.register(com.queenbee.kingdomguild.bounty.BountyEvents.class);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == CreativeModeTabs.OP_BLOCKS && e.hasPermissions()) {
            e.accept(ModItems.GUILD_SEAL.get());
            e.accept(ModItems.GUILD_CARD.get());
        }
        if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) e.accept(ModItems.BOUNTY_PAPER.get());
    }
}
