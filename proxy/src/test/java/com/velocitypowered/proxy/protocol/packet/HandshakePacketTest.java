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

package com.velocitypowered.proxy.protocol.packet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.velocitypowered.api.network.ProtocolVersion;
import com.velocitypowered.proxy.protocol.ProtocolUtils;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.util.ReferenceCountUtil;
import org.junit.jupiter.api.Test;

class HandshakePacketTest {

  private static ByteBuf encodeHandshake(String serverAddress) {
    ByteBuf buf = Unpooled.buffer();
    ProtocolUtils.writeVarInt(buf, ProtocolVersion.MINECRAFT_1_21.getProtocol());
    ProtocolUtils.writeString(buf, serverAddress);
    buf.writeShort(25565);
    ProtocolUtils.writeVarInt(buf, 1);
    return buf;
  }

  @Test
  void decodeAcceptsShortHostname() {
    HandshakePacket packet = new HandshakePacket();
    ByteBuf buf = encodeHandshake("localhost");
    try {
      packet.decode(buf, ProtocolUtils.Direction.SERVERBOUND, null);
      assertEquals("localhost", packet.getServerAddress());
      assertEquals(25565, packet.getPort());
    } finally {
      ReferenceCountUtil.release(buf);
    }
  }

  @Test
  void decodeAcceptsHostnameLongerThanLegacyForgeLimit() {
    // The previous 261-character cap (255 + Forge marker length) silently disconnected clients
    // whose forwarded hostname exceeded it. This must now succeed.
    String longHostname = "x".repeat(300);
    HandshakePacket packet = new HandshakePacket();
    ByteBuf buf = encodeHandshake(longHostname);
    try {
      packet.decode(buf, ProtocolUtils.Direction.SERVERBOUND, null);
      assertEquals(longHostname, packet.getServerAddress());
    } finally {
      ReferenceCountUtil.release(buf);
    }
  }

  @Test
  void decodeAcceptsHostnameUpToShortMaxValue() {
    String maxHostname = "x".repeat(Short.MAX_VALUE);
    HandshakePacket packet = new HandshakePacket();
    ByteBuf buf = encodeHandshake(maxHostname);
    try {
      packet.decode(buf, ProtocolUtils.Direction.SERVERBOUND, null);
      assertEquals(maxHostname, packet.getServerAddress());
    } finally {
      ReferenceCountUtil.release(buf);
    }
  }

  @Test
  void decodeRejectsHostnameLongerThanShortMaxValue() {
    String tooLong = "x".repeat(Short.MAX_VALUE + 1);
    HandshakePacket packet = new HandshakePacket();
    ByteBuf buf = encodeHandshake(tooLong);
    try {
      assertThrows(Exception.class,
          () -> packet.decode(buf, ProtocolUtils.Direction.SERVERBOUND, null));
    } finally {
      ReferenceCountUtil.release(buf);
    }
  }

  @Test
  void decodeExpectedMaxLengthMatchesShortMaxValueBound() {
    HandshakePacket packet = new HandshakePacket();
    assertEquals(9 + (Short.MAX_VALUE * 3),
        packet.decodeExpectedMaxLength(null, ProtocolUtils.Direction.SERVERBOUND, null));
  }
}
