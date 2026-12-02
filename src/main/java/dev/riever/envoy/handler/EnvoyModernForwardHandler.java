package dev.riever.envoy.handler;

import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import dev.riever.envoy.config.PlayerInfoForwarding;
import dev.riever.envoy.velocity.Connections;
import dev.riever.envoy.velocity.Packets;
import dev.riever.envoy.velocity.PlayerDataForwarding;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import org.slf4j.Logger;

import java.util.Map;

/**
 * Answers Velocity's MODERN forwarding login-plugin request (velocity:player_info)
 * for backends configured with {@link PlayerInfoForwarding#MODERN}.
 *
 * This replaces a global {@code ServerLoginPluginMessageEvent} subscriber. A
 * subscriber forced Velocity's backend {@code LoginSessionHandler} into its
 * asynchronous reply path ({@code CompletableFuture.thenAcceptAsync(...)}), which
 * defers writing the {@code LoginPluginResponsePacket} to the backend event loop.
 * When a backend (e.g. VeloAuth's embedded limbo) advances to PLAY before that
 * callback runs, Velocity's {@code PlayPacketQueueOutboundHandler} replays the
 * login-stage response inside PLAY and the encoder throws
 * {@code IllegalArgumentException: Unable to find id for LoginPluginResponsePacket}.
 *
 * Instead we observe the request inbound, and for MODERN backends we consume it
 * and write the reply synchronously - on the backend event loop, before the session
 * handler returns - so the packet stays in LOGIN where it belongs. Backends that do
 * not use MODERN are left entirely to Velocity's normal (synchronous) handling.
 */
public class EnvoyModernForwardHandler extends ChannelInboundHandlerAdapter {

    private final ProxyServer proxy;
    private final Map<String, PlayerInfoForwarding> serverConfig;
    private final PlayerInfoForwarding defaultMode;
    private final Logger logger;

    public EnvoyModernForwardHandler(ProxyServer proxy,
                                     Map<String, PlayerInfoForwarding> serverConfig,
                                     PlayerInfoForwarding defaultMode,
                                     Logger logger) {
        this.proxy = proxy;
        this.serverConfig = serverConfig;
        this.defaultMode = defaultMode != null ? defaultMode : PlayerInfoForwarding.NONE;
        this.logger = logger;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (!isModern(ctx)) {
            ctx.pipeline().remove(this);
            ctx.fireChannelRead(msg);
            return;
        }
        if (msg != null && Packets.isLoginPluginMessage(msg)) {
            String channel = Packets.getLoginPluginChannel(msg);
            if (PlayerDataForwarding.INFO_CHANNEL.equals(channel)) {
                try {
                    reply(ctx, msg);
                    return; // consumed: Velocity must not send its own (success=false) reply
                } catch (RuntimeException e) {
                    logger.error("Failed to answer modern forwarding request; falling back to Velocity: ", e);
                    // fall through and let Velocity answer so the login is not left hanging
                }
            }
        }
        ctx.fireChannelRead(msg);
    }

    private void reply(ChannelHandlerContext ctx, Object request) {
        ServerConnection serverConn = Connections.getVelocityServerConnection(ctx.channel());
        if (serverConn == null) {
            throw new IllegalStateException("ServerConnection unavailable for modern forwarding");
        }
        int version = Packets.loginPluginVersion(request);
        byte[] secret = PlayerDataForwarding.getForwardingSecret(proxy.getConfiguration());
        byte[] data = PlayerDataForwarding.createForwardingData(serverConn, secret, version);
        Object response = Packets.createLoginPluginResponse(request, data);

        // Write on the channel (not ctx) so the response traverses the full outbound
        // pipeline, including Velocity's minecraft-encoder, and is framed correctly.
        // This runs synchronously on the backend event loop, so the packet is encoded
        // in LOGIN, never deferred to (and queued in) PLAY.
        ctx.channel().writeAndFlush(response);
        ctx.channel().attr(EnvoyModernHandler.INFO_FORWARDED).set(true);
    }

    private boolean isModern(ChannelHandlerContext ctx) {
        String serverName = Connections.getServerName(ctx.channel());
        PlayerInfoForwarding mode =
                serverName == null ? defaultMode : serverConfig.getOrDefault(serverName, defaultMode);
        return PlayerInfoForwarding.MODERN.equals(mode);
    }
}