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

package com.velocitypowered.proxy.protocol.netty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.velocitypowered.proxy.protocol.packet.LegacyHandshakePacket;
import com.velocitypowered.proxy.protocol.packet.LegacyPingPacket;
import com.velocitypowered.proxy.protocol.packet.legacyping.LegacyMinecraftPingVersion;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LegacyPingDecoderTest {

  private static final long GRACE_PERIOD_MILLIS = 100;

  private EmbeddedChannel channel;

  @AfterEach
  void tearDown() {
    if (channel != null) {
      channel.finishAndReleaseAll();
    }
  }

  private EmbeddedChannel newChannel() {
    channel = new EmbeddedChannel();
    channel.freezeTime();
    channel.pipeline().addLast(new LegacyPingDecoder());
    return channel;
  }

  private static void writeLegacyString(ByteBuf buf, String value) {
    buf.writeShort(value.length());
    buf.writeCharSequence(value, StandardCharsets.UTF_16BE);
  }

  @Test
  void singleFeByteWaitsForGracePeriodThenFiresMinecraft13Ping() {
    EmbeddedChannel ch = newChannel();

    ch.writeInbound(Unpooled.buffer().writeByte(0xFE));
    assertNull(ch.readInbound(), "ping must not fire before the grace period elapses");

    ch.advanceTimeBy(GRACE_PERIOD_MILLIS, TimeUnit.MILLISECONDS);
    ch.runScheduledPendingTasks();

    LegacyPingPacket packet = ch.readInbound();
    assertEquals(LegacyMinecraftPingVersion.MINECRAFT_1_3, packet.getVersion());
  }

  @Test
  void feFollowedByOneWaitsForGracePeriodThenFiresMinecraft14Ping() {
    EmbeddedChannel ch = newChannel();

    ch.writeInbound(Unpooled.buffer().writeByte(0xFE));
    ch.writeInbound(Unpooled.buffer().writeByte(0x01));
    assertNull(ch.readInbound(), "ping must not fire before the grace period elapses");

    ch.advanceTimeBy(GRACE_PERIOD_MILLIS, TimeUnit.MILLISECONDS);
    ch.runScheduledPendingTasks();

    LegacyPingPacket packet = ch.readInbound();
    assertEquals(LegacyMinecraftPingVersion.MINECRAFT_1_4, packet.getVersion());
  }

  @Test
  void fullExtended16PingFiresImmediatelyWithoutWaiting() {
    ByteBuf buf = Unpooled.buffer();
    buf.writeByte(0xFE);
    buf.writeByte(0x01);
    buf.writeByte(0xFA);
    writeLegacyString(buf, "MC|PingHost");
    buf.writeShort(7); // remaining length placeholder, only skipped
    buf.writeByte(74); // protocol version placeholder, only skipped
    writeLegacyString(buf, "localhost");
    buf.writeInt(25577);

    EmbeddedChannel ch = newChannel();
    ch.writeInbound(buf);

    LegacyPingPacket packet = ch.readInbound();
    assertEquals(LegacyMinecraftPingVersion.MINECRAFT_1_6, packet.getVersion());
    assertEquals("localhost", packet.getVhost().getHostString());
    assertEquals(25577, packet.getVhost().getPort());
  }

  @Test
  void feThenNonLegacyByteIsForwardedAsRawBytesWithoutFiringPing() {
    EmbeddedChannel ch = newChannel();

    ch.writeInbound(Unpooled.buffer().writeByte(0xFE));
    assertNull(ch.readInbound());

    // A modern varint-length frame can start with 0xFE too; a second byte that is not 0x01
    // means this was never a legacy ping, so the decoder must remove itself and forward the
    // original bytes unchanged instead of firing the pending legacy ping later.
    ch.writeInbound(Unpooled.buffer().writeByte(0x05));

    ByteBuf forwarded = ch.readInbound();
    assertEquals(2, forwarded.readableBytes());
    assertEquals((short) 0xFE, forwarded.getUnsignedByte(0));
    assertEquals((short) 0x05, forwarded.getUnsignedByte(1));
    ReferenceCountUtil.release(forwarded);

    // The pending 1.3 ping must have been cancelled: advancing time must not produce a packet.
    ch.advanceTimeBy(GRACE_PERIOD_MILLIS, TimeUnit.MILLISECONDS);
    ch.runScheduledPendingTasks();
    assertNull(ch.readInbound());
  }

  @Test
  void legacyHandshakeByteProducesPacketImmediately() {
    EmbeddedChannel ch = newChannel();

    ByteBuf buf = Unpooled.buffer();
    buf.writeByte(0x02);
    buf.writeByte(0x00);

    ch.writeInbound(buf);

    LegacyHandshakePacket packet = ch.readInbound();
    assertTrue(packet instanceof LegacyHandshakePacket);
  }

  @Test
  void unrecognizedFirstByteIsForwardedUnchanged() {
    EmbeddedChannel ch = newChannel();

    ch.writeInbound(Unpooled.buffer().writeByte(0x10));

    ByteBuf forwarded = ch.readInbound();
    assertEquals(1, forwarded.readableBytes());
    assertEquals((short) 0x10, forwarded.getUnsignedByte(0));
    ReferenceCountUtil.release(forwarded);
  }

  @Test
  void pendingPingDoesNotFireAfterChannelBecomesInactive() {
    EmbeddedChannel ch = newChannel();

    ch.writeInbound(Unpooled.buffer().writeByte(0xFE));
    assertNull(ch.readInbound());

    ch.close();
    ch.advanceTimeBy(GRACE_PERIOD_MILLIS, TimeUnit.MILLISECONDS);
    ch.runScheduledPendingTasks();

    assertNull(ch.readInbound());
  }
}
