package org.purpurmc.purpur;

import com.destroystokyo.paper.util.VersionFetcher;
import io.papermc.paper.ServerBuildInfo;
import net.kyori.adventure.text.Component;

/** Y-Kernel: update checks are disabled, nothing is fetched from the network. */
public class PurpurVersionFetcher implements VersionFetcher {
    /** 0 = "up to date" for the /version command (no remote lookup). */
    public int distance() {
        return 0;
    }

    @Override
    public long getCacheTime() {
        return Long.MAX_VALUE;
    }

    @Override
    public Component getVersionMessage() {
        final ServerBuildInfo info = ServerBuildInfo.buildInfo();
        return Component.text("You are running Y-Kernel " + info.asString(ServerBuildInfo.StringRepresentation.VERSION_SIMPLE)
            + ". Update checks are disabled.");
    }
}
