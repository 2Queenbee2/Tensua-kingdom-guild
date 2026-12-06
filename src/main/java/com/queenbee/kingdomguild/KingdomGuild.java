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
        modBus.addListener(GuildNetwork::register);
        modBus.addListener(KingdomGuild::creativeTabs);

        GuildConfig.load();
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent e) -> GuildConfig.load());
        NeoForge.EVENT_BUS.addListener(GuildCommands::register);
        NeoForge.EVENT_BUS.addListener(GuildPermissions::register);
        NeoForge.EVENT_BUS.register(GuildEvents.class);
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent e) {
        if (e.getTabKey() == CreativeModeTabs.OP_BLOCKS && e.hasPermissions()) {
            e.accept(ModItems.GUILD_SEAL.get());
            e.accept(ModItems.GUILD_CARD.get());
        }
    }
}
