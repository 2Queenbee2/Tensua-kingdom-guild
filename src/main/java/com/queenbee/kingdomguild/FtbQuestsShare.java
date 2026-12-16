package com.queenbee.kingdomguild;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.KillTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.*;

/** FTB Quests side of party boss kills. Only loaded when FTB Quests is installed. */
final class FtbQuestsShare {
    /** Counts the kill for each member's FTB team (skipping the killer's team, which FTB already counted). Returns who got it. */
    static List<ServerPlayer> credit(ServerPlayer killer, List<ServerPlayer> members, LivingEntity boss) {
        ServerQuestFile file = ServerQuestFile.INSTANCE;
        List<ServerPlayer> out = new ArrayList<>();
        if (file == null) return out;
        List<KillTask> tasks = file.collect(KillTask.class);
        if (tasks.isEmpty()) return out;
        Set<UUID> done = new HashSet<>();
        file.getTeamData(killer).ifPresent(td -> done.add(td.getTeamId()));
        for (ServerPlayer m : members) {
            Optional<TeamData> otd = file.getTeamData(m);
            if (otd.isEmpty()) continue;
            TeamData td = otd.get();
            if (!done.add(td.getTeamId())) continue;      // same FTB team already counted
            for (KillTask t : tasks)
                if (td.getProgress(t) < t.getMaxProgress() && td.canStartTasks(t.getQuest())) t.kill(td, boss);
            out.add(m);
        }
        return out;
    }

    private FtbQuestsShare() {}
}
