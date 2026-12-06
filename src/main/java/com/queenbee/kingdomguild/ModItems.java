package com.queenbee.kingdomguild;

import com.queenbee.kingdomguild.item.BountyPaperItem;
import com.queenbee.kingdomguild.item.GuildCardItem;
import com.queenbee.kingdomguild.item.GuildSealItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(KingdomGuild.MODID);

    public static final DeferredItem<GuildCardItem> GUILD_CARD = ITEMS.register("guild_card",
            () -> new GuildCardItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));
    public static final DeferredItem<GuildSealItem> GUILD_SEAL = ITEMS.register("guild_seal",
            () -> new GuildSealItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public static final DeferredItem<BountyPaperItem> BOUNTY_PAPER = ITEMS.register("bounty_paper",
            () -> new BountyPaperItem(new Item.Properties().stacksTo(16)));

    /** Only used as the note shown in a bounty board's item frames. */
    public static final DeferredItem<Item> PINNED_BOUNTY = ITEMS.register("pinned_bounty",
            () -> new Item(new Item.Properties().stacksTo(1)));

    private ModItems() {}
}
