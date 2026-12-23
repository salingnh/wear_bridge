package vn.nam.wearbridge;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class PacketTest {
    private static final long NOW = 2_000_000L;
    @Test public void vietnameseMessageWithMaxPreviewRoundTrips() throws Exception {
        byte[] image = new byte[Packet.MAX_IMAGE];
        Arrays.fill(image, (byte)99);
        Packet p = new Packet("msg","ab","Zalo","Ánh","Ảnh đây 📷",NOW,image);
        byte[] encoded = p.encode();
        assertTrue(encoded.length < Packet.LIMIT);
        Packet q = Packet.decode(encoded, NOW);
        assertNotNull(q);
        assertEquals("Ánh", q.sender);
        assertEquals("Ảnh đây 📷", q.text);
        assertArrayEquals(image, q.jpeg);
    }
    @Test public void avatarRoundTripsAndTheLargestPacketStillFits() throws Exception {
        byte[] avatar = new byte[Packet.MAX_AVATAR];
        byte[] image = new byte[Packet.MAX_IMAGE];
        String token = "d36a917d-7afd-479e-a3d7-2b8dfacd56e4";
        // Control characters expand sixfold in JSON.
        String name = "a" + "\u0001".repeat(118) + "a";
        Packet largest = new Packet("msg", "ab", "a" + "\u0001".repeat(38) + "a", name,
                "a" + "\u0001".repeat(498) + "a", NOW, image, token, token)
                .withConversation(token, name, true).withAvatar(avatar).withRequestResponse();
        byte[] encoded = largest.encode();
        // Android's encoder also escapes slashes, about one Base64 character in 64.
        assertTrue(encoded.length + (Packet.MAX_IMAGE + Packet.MAX_AVATAR) * 4 / 3 / 64 < Packet.LIMIT);
        Packet decoded = Packet.decode(encoded, NOW);
        assertArrayEquals(avatar, decoded.avatar);
        assertArrayEquals(image, decoded.jpeg);
        assertArrayEquals(avatar, Packet.decode(new Packet("call", "ab", "Zalo", "Ánh", "", NOW, null)
                .withAvatar(avatar).encode(), NOW).avatar);
        assertNull(new Packet("msg", "ab", "Zalo", "Ánh", "", NOW, null).withAvatar(new byte[Packet.MAX_AVATAR + 1]).avatar);
    }
    @Test public void lateClearStillEndsACardThatCanBeUp() throws Exception {
        Packet clear = new Packet("clear", "call", "", "", "", NOW, null);
        assertNotNull(Packet.decode(clear.encode(), NOW + Packet.RING_TTL - 1));
        assertNull(Packet.decode(clear.encode(), NOW + Packet.RING_TTL));
        Packet call = new Packet("call", "call", "Zalo", "Fixture", "", NOW, null);
        assertNull(Packet.decode(call.encode(), NOW + Packet.CALL_TTL));
        assertEquals(NOW + Packet.RING_TTL, call.ringsUntil());
    }

    @Test public void staleCallAndFutureMessageAreIgnored() throws Exception {
        assertNull(Packet.decode(new Packet("call","ab","Zalo","","",NOW-30_000,null).encode(), NOW));
        assertNull(Packet.decode(new Packet("msg","ab","Zalo","","",NOW+20_000,null).encode(), NOW));
        assertNotNull(Packet.decode(new Packet("clear","ab","Zalo","","",NOW-1_000,null).encode(), NOW));
    }
    @Test public void rejectsOversizedPacketsUnknownKindsAndVersions() throws Exception {
        assertNull(Packet.decode(new byte[Packet.LIMIT + 1], NOW));
        assertNull(Packet.decode(new Packet("unexpected","ab","Zalo","","",NOW,null).encode(), NOW));
        assertNull(Packet.decode("{\"v\":1,\"kind\":\"msg\",\"id\":\"legacy\",\"at\":2000000}"
                .getBytes(StandardCharsets.UTF_8), NOW));
    }
    @Test public void boundsTextAndPreview() throws Exception {
        Packet p = new Packet("msg","ab","Zalo","Lan","a".repeat(499)+"📷",NOW,new byte[Packet.MAX_IMAGE+1]);
        assertEquals(499, p.text.length());
        assertNull(Packet.decode(p.encode(), NOW).jpeg);
    }
    @Test public void replyRoundTripsWithVietnameseTextAndExpires() throws Exception {
        String token = "d36a917d-7afd-479e-a3d7-2b8dfacd56e4";
        Packet message = new Packet("msg", "chat", "SMS", "Hà", "Bạn khỏe không?", NOW, null, token);
        assertEquals(token, Packet.decode(message.encode(), NOW).replyToken);
        Packet reply = new Packet("reply", token, "", "", "Mình khỏe, cảm ơn!", NOW, null);
        assertEquals("Mình khỏe, cảm ơn!", Packet.decode(reply.encode(), NOW).text);
        assertNull(Packet.decode(reply.encode(), NOW + Packet.CALL_TTL));
    }

    @Test public void onlyValidReplyTokensAndReceiptStatesAreAccepted() throws Exception {
        String token = "d36a917d-7afd-479e-a3d7-2b8dfacd56e4";
        assertNull(Packet.decode(new Packet("msg", "chat", "SMS", "", "Text", NOW, null, "chat").encode(), NOW));
        assertNull(Packet.decode(new Packet("reply", "chat", "", "", "Text", NOW, null).encode(), NOW));
        assertNull(Packet.decode(new Packet("reply", token, "", "", "   ", NOW, null).encode(), NOW));
        assertNull(Packet.decode(new Packet("receipt", token, "", "", "delivered", NOW, null).encode(), NOW));
        Packet receipt = new Packet("receipt", token, "", "", Packet.ACCEPTED, NOW, null);
        assertEquals(Packet.ACCEPTED, Packet.decode(receipt.encode(), NOW).text);
    }

    @Test public void callControlIsRestrictedToAValidTokenDirectionAndCommand() throws Exception {
        String token = "d36a917d-7afd-479e-a3d7-2b8dfacd56e4";
        Packet card = new Packet("call", "ring", "Zalo", "Fixture", "", NOW, null, "", "", token);
        assertEquals(token, Packet.decode(card.encode(), NOW).callToken);
        Packet tap = new Packet(Packet.CALL_ACTION, token, "", "", Packet.ANSWER, NOW, null);
        assertEquals(Packet.ANSWER, Packet.decode(tap.encode(), NOW).text);
        assertNull(Packet.decode(tap.encode(), NOW + Packet.CALL_TTL));
        assertNull(Packet.decode(new Packet(Packet.CALL_ACTION, token, "", "", "hangup", NOW, null).encode(), NOW));
        assertNull(Packet.decode(new Packet("msg", "id", "", "", "", NOW, null, "", "", token).encode(), NOW));
    }
}
