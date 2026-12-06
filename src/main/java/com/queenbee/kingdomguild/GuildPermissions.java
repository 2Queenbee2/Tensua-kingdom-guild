package com.queenbee.kingdomguild;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

/**
 * Permission nodes (LuckPerms picks these up through NeoForge's permission API):
 *   kingdom_guild.create   found a guild without being King or sponsored; still needs a kingdom (default: nobody)
 *   kingdom_guild.sponsor  use /sponsor (still needs King/Lord kingdom rank) (default: everyone)
 *   kingdom_guild.add      link NPCs to guilds with /guild add and /guild unlink (default: ops)
 *   kingdom_guild.admin    /guildadmin                                      (default: ops)
 */
public final class GuildPermissions {
    public static final PermissionNode<Boolean> CREATE = new PermissionNode<>(KingdomGuild.MODID, "create",
            PermissionTypes.BOOLEAN, (player, uuid, ctx) -> false); // nobody by default, ops included; grant it in LuckPerms
    public static final PermissionNode<Boolean> SPONSOR = new PermissionNode<>(KingdomGuild.MODID, "sponsor",
            PermissionTypes.BOOLEAN, (player, uuid, ctx) -> true);
    public static final PermissionNode<Boolean> ADD = new PermissionNode<>(KingdomGuild.MODID, "add",
            PermissionTypes.BOOLEAN, (player, uuid, ctx) -> player != null && player.hasPermissions(2));
    public static final PermissionNode<Boolean> ADMIN = new PermissionNode<>(KingdomGuild.MODID, "admin",
            PermissionTypes.BOOLEAN, (player, uuid, ctx) -> player != null && player.hasPermissions(2));

    public static void register(PermissionGatherEvent.Nodes e) {
        e.addNodes(CREATE, SPONSOR, ADD, ADMIN);
    }

    public static boolean has(ServerPlayer p, PermissionNode<Boolean> node) {
        try {
            return Boolean.TRUE.equals(PermissionAPI.getPermission(p, node));
        } catch (Exception e) {
            return p.hasPermissions(2);
        }
    }

    private GuildPermissions() {}
}
