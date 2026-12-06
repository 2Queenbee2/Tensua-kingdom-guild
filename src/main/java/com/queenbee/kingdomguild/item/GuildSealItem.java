package com.queenbee.kingdomguild.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Admin tool: right-click any CustomNPC (or other mob) to turn it into a guild receptionist, again to undo. */
public class GuildSealItem extends Item {
    public GuildSealItem(Properties props) { super(props); }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Admin tool").withStyle(ChatFormatting.RED));
        tooltip.add(Component.literal("Right-click an NPC to make it a guild receptionist.").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Right-click again to remove it.").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public boolean isFoil(ItemStack s) { return true; }
}
