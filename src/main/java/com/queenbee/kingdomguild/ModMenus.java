package com.queenbee.kingdomguild;

import com.queenbee.kingdomguild.bounty.WriteBountyMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, KingdomGuild.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<WriteBountyMenu>> WRITE_BOUNTY =
            MENUS.register("write_bounty", () -> IMenuTypeExtension.create(WriteBountyMenu::new));

    private ModMenus() {}
}
