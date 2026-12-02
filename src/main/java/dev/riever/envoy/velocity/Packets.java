package dev.riever.envoy.velocity;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import dev.riever.envoy.util.ReflectionUtils;

import static dev.riever.envoy.util.ReflectionUtils.invoke;

public class Packets {

    public static boolean isHandshake(Object msg) {
        return Handles.HANDSHAKE_PACKET.isInstance(msg);
    }

    public static boolean isServerLoginSuccess(Object msg) {
        return Handles.SERVER_LOGIN_SUCCESS_PACKET.isInstance(msg);
    }

    public static boolean isLoginPluginMessage(Object msg) {
        return Handles.LOGIN_PLUGIN_MESSAGE_PACKET.isInstance(msg);
    }

    public static String getLoginPluginChannel(Object msg) {
        return (String) invoke(Handles.LPM_GET_CHANNEL, msg);
    }

    /**
     * Builds a positive LoginPluginResponsePacket for the given request that carries
     * the supplied forwarding payload. The packet type is looked up reflectively so
     * Envoy stays compatible across Velocity versions.
     */
    public static Object createLoginPluginResponse(Object request, byte[] payload) {
        int id = (Integer) invoke(Handles.LPM_GET_ID, request);
        return ReflectionUtils.newInstance(Handles.LOGIN_PLUGIN_RESPONSE_PACKET, id, true, Unpooled.wrappedBuffer(payload));
    }

    public static int loginPluginVersion(Object request) {
        ByteBuf content = ((io.netty.buffer.ByteBufHolder) request).content();
        return content.readableBytes() == 1 ? content.getByte(content.readerIndex()) : 1;
    }

    public static String getHandshakeServerAddress(Object handshake) {
        return (String) invoke(Handles.HANDSHAKE_GET_SERVER_ADDRESS, handshake);
    }

    public static void setHandshakeServerAddress(Object handshake, String address) {
        invoke(Handles.HANDSHAKE_SET_SERVER_ADDRESS, handshake, address);
    }
}