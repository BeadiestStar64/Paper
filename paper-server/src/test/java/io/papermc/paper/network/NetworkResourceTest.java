package io.papermc.paper.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.http.DefaultFullHttpRequest;
import io.netty.handler.codec.http.DefaultHttpHeaders;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler.HandshakeComplete;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.CompressionDecoder;
import net.minecraft.network.CompressionEncoder;
import net.minecraft.server.jsonrpc.Connection;
import net.minecraft.server.jsonrpc.JsonRpcLogger;
import net.minecraft.server.jsonrpc.ManagementServer;
import net.minecraft.server.jsonrpc.internalapi.MinecraftApi;
import net.minecraft.server.jsonrpc.security.AuthenticationHandler;
import net.minecraft.server.jsonrpc.security.SecurityConfig;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("Normal")
class NetworkResourceTest {
    @Test
    void managementAuthenticationReleasesRejectedRequest() {
        EmbeddedChannel channel = new EmbeddedChannel(new AuthenticationHandler(new SecurityConfig("test-key"), ""));
        try {
            var request = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.GET, "/", Unpooled.buffer().writeByte(1));
            assertFalse(channel.writeInbound(request));
            assertEquals(0, request.refCnt());
            FullHttpResponse response = channel.readOutbound();
            try {
                assertEquals(HttpResponseStatus.UNAUTHORIZED, response.status());
            } finally {
                response.release();
            }
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void managementAuthenticationTransfersAcceptedRequestOwnership() {
        EmbeddedChannel channel = new EmbeddedChannel(new AuthenticationHandler(new SecurityConfig("test-key"), ""));
        try {
            var request = new DefaultFullHttpRequest(HttpVersion.HTTP_1_1, HttpMethod.GET, "/", Unpooled.buffer().writeByte(1));
            request.headers().set(HttpHeaderNames.AUTHORIZATION, "Bearer test-key");
            assertTrue(channel.writeInbound(request));
            FullHttpRequest forwarded = channel.readInbound();
            try {
                assertSame(request, forwarded);
                assertEquals(1, forwarded.refCnt());
            } finally {
                if (forwarded != null) {
                    forwarded.release();
                }
            }
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void managementChannelExpiresBeforeHandshake() {
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            ManagementServer server = mock(ManagementServer.class);
            Connection connection = activateManagementChannel(channel, server);
            verifyNoInteractions(server);

            channel.advanceTimeBy(30L, TimeUnit.SECONDS);
            channel.runScheduledPendingTasks();
            assertFalse(channel.isOpen());
            verify(server).onDisconnected(connection);
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void managementChannelRegistersAfterHandshakeAndStaysOpen() {
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            ManagementServer server = mock(ManagementServer.class);
            Connection connection = activateManagementChannel(channel, server);
            verifyNoInteractions(server);

            channel.pipeline().fireUserEventTriggered(new HandshakeComplete("/", new DefaultHttpHeaders(), "minecraft-v1"));
            verify(server).onConnected(connection);

            channel.advanceTimeBy(30L, TimeUnit.SECONDS);
            channel.runScheduledPendingTasks();
            assertTrue(channel.isOpen());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void javaCompressionHandlesUncompressedAndConsecutiveCompressedFrames() {
        int threshold = 8;
        EmbeddedChannel encoder = new EmbeddedChannel(new CompressionEncoder(threshold));
        EmbeddedChannel decoder = new EmbeddedChannel(new CompressionDecoder(null, threshold, true));
        try {
            for (String message : new String[]{"short", "A message above the compression threshold", "A second compressed message"}) {
                assertTrue(encoder.writeOutbound(Unpooled.copiedBuffer(message, StandardCharsets.UTF_8)));
                ByteBuf encoded = encoder.readOutbound();
                assertTrue(decoder.writeInbound(encoded));
                ByteBuf decoded = decoder.readInbound();
                try {
                    assertEquals(message, decoded.toString(StandardCharsets.UTF_8));
                } finally {
                    decoded.release();
                }
            }
        } finally {
            decoder.finishAndReleaseAll();
            encoder.finishAndReleaseAll();
        }
    }

    private static Connection activateManagementChannel(EmbeddedChannel channel, ManagementServer server) {
        channel.freezeTime();
        Connection connection = new Connection(channel, server, mock(MinecraftApi.class), new JsonRpcLogger());
        channel.pipeline().addLast(connection).fireChannelActive();
        return connection;
    }
}
