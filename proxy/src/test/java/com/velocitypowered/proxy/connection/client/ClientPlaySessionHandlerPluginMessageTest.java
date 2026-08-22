/*
 * Copyright (C) 2018-2026 Velocity Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.velocitypowered.proxy.connection.client;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.velocitypowered.api.network.ProtocolVersion;
import com.velocitypowered.proxy.VelocityServer;
import com.velocitypowered.proxy.connection.MinecraftConnection;
import com.velocitypowered.proxy.connection.backend.VelocityServerConnection;
import com.velocitypowered.proxy.event.VelocityEventManager;
import com.velocitypowered.proxy.protocol.StateRegistry;
import com.velocitypowered.proxy.protocol.packet.PluginMessagePacket;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.util.ReferenceCountUtil;
import java.util.HashSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClientPlaySessionHandlerPluginMessageTest {

  private VelocityServer server;
  private ConnectedPlayer player;
  private ClientPlaySessionHandler handler;

  @BeforeEach
  void setUp() {
    server = mock(VelocityServer.class);
    when(server.getEventManager()).thenReturn(mock(VelocityEventManager.class));

    player = mock(ConnectedPlayer.class);
    when(player.getProtocolVersion()).thenReturn(ProtocolVersion.MINECRAFT_1_21);
    when(player.getClientsideChannels()).thenReturn(new HashSet<>());

    handler = new ClientPlaySessionHandler(server, player);
  }

  private static PluginMessagePacket brandPacket() {
    ByteBuf content = Unpooled.buffer();
    content.writeByte(4);
    content.writeCharSequence("test", java.nio.charset.StandardCharsets.UTF_8);
    return new PluginMessagePacket("minecraft:brand", content);
  }

  @Test
  void handleUsesConnectionInFlightWhenNoConnectedServer() {
    VelocityServerConnection inFlight = mock(VelocityServerConnection.class);
    MinecraftConnection backend = mock(MinecraftConnection.class);
    when(backend.getState()).thenReturn(StateRegistry.PLAY);
    when(inFlight.getConnection()).thenReturn(backend);

    when(player.getConnectedServer()).thenReturn(null);
    when(player.getConnectionInFlight()).thenReturn(inFlight);

    PluginMessagePacket packet = brandPacket();
    assertTrue(handler.handle(packet));
    verify(backend).write(any(PluginMessagePacket.class));
    ReferenceCountUtil.release(packet);
  }

  @Test
  void handlePrefersConnectedServerOverConnectionInFlight() {
    VelocityServerConnection connected = mock(VelocityServerConnection.class);
    MinecraftConnection connectedBackend = mock(MinecraftConnection.class);
    when(connectedBackend.getState()).thenReturn(StateRegistry.PLAY);
    when(connected.getConnection()).thenReturn(connectedBackend);

    VelocityServerConnection inFlight = mock(VelocityServerConnection.class);
    MinecraftConnection inFlightBackend = mock(MinecraftConnection.class);
    when(inFlight.getConnection()).thenReturn(inFlightBackend);

    when(player.getConnectedServer()).thenReturn(connected);
    when(player.getConnectionInFlight()).thenReturn(inFlight);

    PluginMessagePacket packet = brandPacket();
    assertTrue(handler.handle(packet));
    verify(connectedBackend).write(any(PluginMessagePacket.class));
    verify(inFlightBackend, never()).write(any());
    ReferenceCountUtil.release(packet);
  }

  @Test
  void handleReturnsTrueWithoutWritingWhenNoServerAvailable() {
    when(player.getConnectedServer()).thenReturn(null);
    when(player.getConnectionInFlight()).thenReturn(null);

    PluginMessagePacket packet = brandPacket();
    assertTrue(handler.handle(packet));
    ReferenceCountUtil.release(packet);
  }
}
