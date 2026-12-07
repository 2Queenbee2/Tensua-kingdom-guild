package com.queenbee.kingdomguild.client;

import com.queenbee.kingdomguild.network.OpenBoardPayload;
import com.queenbee.kingdomguild.network.OpenCardPayload;
import com.queenbee.kingdomguild.network.OpenReceptionPayload;
import net.minecraft.client.Minecraft;

/** Only ever called on the client. */
public final class ClientHandlers {
    public static void openCard(OpenCardPayload p) { Minecraft.getInstance().setScreen(new GuildCardScreen(p)); }

    public static void openReception(OpenReceptionPayload p) { Minecraft.getInstance().setScreen(new ReceptionScreen(p)); }

    public static void bountyQuote(com.queenbee.kingdomguild.network.BountyQuotePayload p) {
        if (net.minecraft.client.Minecraft.getInstance().screen instanceof WriteBountyScreen w) w.setQuote(p.lines(), p.problem());
    }

    public static void openBoard(OpenBoardPayload p) { Minecraft.getInstance().setScreen(new BoardScreen(p)); }

    public static void openTrial(com.queenbee.kingdomguild.network.OpenTrialPayload p) { Minecraft.getInstance().setScreen(new TrialScreen(p)); }

    private ClientHandlers() {}
}
