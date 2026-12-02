package dev.riever.envoy;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import dev.riever.envoy.config.EnvoyConfig;
import dev.riever.envoy.config.EnvoyConfigManager;
import dev.riever.envoy.config.PlayerInfoForwarding;
import dev.riever.envoy.inject.VelocityInjector;
import dev.riever.envoy.velocity.PlayerDataForwarding;
import dev.riever.envoy.velocity.VelocitySupport;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

@Plugin(
        id = "envoy",
        name = "Envoy",
        version = BuildConstants.VERSION,
        url = "https://github.com/rieverholic/Envoy",
        description = "A plugin that brings per-server information forwarding to Velocity",
        authors = {"Riever"}
)
public class Envoy {
    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;

    private final Map<String, PlayerInfoForwarding> serverConfig;
    private PlayerInfoForwarding defaultForwardingMode = PlayerInfoForwarding.NONE;

    @Inject
    public Envoy(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
        this.server = server;
        this.logger = logger;
        this.dataDirectory = dataDirectory;

        this.serverConfig = new HashMap<>();

        logger.info("Hello from Envoy!");
    }

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        try {
            VelocitySupport.verify();
        } catch (IllegalStateException e) {
            logger.error("Failed to initialize Envoy!", e);
            return;
        }
        if (PlayerDataForwarding.getForwardConfig(this.server.getConfiguration()) != PlayerInfoForwarding.NONE) {
            logger.warn("Information forwarding must be disabled in root configuration! Envoy will be no-op.");
            return;
        }
        Path configFile = this.dataDirectory.resolve("config.yml");
        EnvoyConfigManager configManager = new EnvoyConfigManager(configFile, logger);
        EnvoyConfig config = configManager.initialize();
        this.defaultForwardingMode = config.defaultForwardingMode();
        for (EnvoyConfig.Server server : config.servers()) {
            this.serverConfig.put(server.name(), server.forwardingMode());
        }
        VelocityInjector injector = new VelocityInjector(this.server, this.logger, Map.copyOf(this.serverConfig), this.defaultForwardingMode);
        injector.inject();
    }
}
