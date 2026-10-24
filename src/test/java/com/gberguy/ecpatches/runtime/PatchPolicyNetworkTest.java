package com.gberguy.ecpatches.runtime;

import com.gberguy.ecpatches.core.PatchSettings;
import com.gberguy.ecpatches.core.PatchId;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;
import static com.gberguy.ecpatches.runtime.AstralPerkNetworkTest.*;

public class PatchPolicyNetworkTest {
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory;

    @org.junit.jupiter.api.Test
    void onlyClientDependentActiveFixesRequireThePolicyProtocol() throws Exception {
        AstralPerkNetworkTest.Fixture fixture = new AstralPerkNetworkTest.Fixture(false, "com/gberguy/ecpatches/runtime/PatchPolicyNetwork");
        java.lang.reflect.Method requires = fixture.network.getDeclaredMethod("requiresClient", PatchSettings.class, java.util.function.Predicate.class);
        requires.setAccessible(true);
        for (PatchId enabled : PatchId.values()) {
            StringBuilder config = new StringBuilder();
            for (PatchId id : PatchId.values()) config.append(id.key).append('=').append(id == enabled).append('\n');
            java.nio.file.Path file = directory.resolve("ect.cfg");
            java.nio.file.Files.write(file, config.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            PatchSettings settings = PatchSettings.read(file.toFile());
            assertEquals(enabled.requiresClientPolicy(), requires.invoke(null, settings, (java.util.function.Predicate<String>) mod -> true), enabled.key);
            assertEquals(enabled == PatchId.PLAYER_SATURATION, requires.invoke(null, settings, (java.util.function.Predicate<String>) mod -> false), enabled.key);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sourceAndReleaseHandlersApplyPolicyBeforeLoginAndRejectInvalidOrClientSuppliedPolicy(boolean release) throws Exception {
        AstralPerkNetworkTest.Fixture fixture = new AstralPerkNetworkTest.Fixture(release, "com/gberguy/ecpatches/runtime/PatchPolicyNetwork");
        fixture.network.getMethod("initialize").invoke(null);
        Field policy = fixture.network.getDeclaredField("serverPolicy"), required = fixture.network.getDeclaredField("required");
        policy.setAccessible(true);
        required.setAccessible(true);
        policy.set(null, PatchSettings.original().encodePolicy());
        required.setBoolean(null, true);
        Object manager = fixture.make(Manager.class);
        Object dispatcher = fixture.make(Dispatcher.class, manager);
        Object handshake = fixture.make(CustomEvent.class, fixture.make(Handshake.class, dispatcher));
        fixture.call("handshake", CustomEvent.class, handshake);
        assertTrue(fixture.type(Dispatcher.class).getField("rejected").getBoolean(dispatcher));
        fixture.type(Dispatcher.class).getField("rejected").setBoolean(dispatcher, false);
        Object server = fixture.type(TestSide.class).getField("SERVER").get(null), client = fixture.type(TestSide.class).getField("CLIENT").get(null);
        fixture.call("registration", Registration.class, fixture.make(Registration.class, manager, server, true));
        fixture.call("handshake", CustomEvent.class, handshake);
        assertFalse(fixture.type(Dispatcher.class).getField("rejected").getBoolean(dispatcher));
        Object packet = fixture.type(Dispatcher.class).getField("sent").get(dispatcher);
        assertNotNull(packet);
        ByteBuf payload = (ByteBuf) fixture.type(Packet.class).getMethod("payload").invoke(packet);
        fixture.call("registration", Registration.class, fixture.make(Registration.class, manager, client, true));
        fixture.call("receive", ClientPacket.class, fixture.make(ClientPacket.class, manager, packet));
        assertEquals(0, payload.refCnt());
        fixture.call("connected", Connected.class, fixture.make(Connected.class, manager));
        assertFalse(fixture.type(Manager.class).getField("closed").getBoolean(manager));
        Object next = fixture.make(Manager.class);
        fixture.call("registration", Registration.class, fixture.make(Registration.class, next, client, true));
        fixture.call("connected", Connected.class, fixture.make(Connected.class, next));
        assertTrue(fixture.type(Manager.class).getField("closed").getBoolean(next));
        Object corrupt = fixture.make(Manager.class);
        fixture.call("registration", Registration.class, fixture.make(Registration.class, corrupt, client, true));
        ByteBuf bytes = Unpooled.wrappedBuffer(new byte[22]);
        fixture.call("receive", ClientPacket.class, fixture.make(ClientPacket.class, corrupt, fixture.make(Packet.class, fixture.make(Buffer.class, bytes), "ect_policy_v1")));
        assertTrue(fixture.type(Manager.class).getField("closed").getBoolean(corrupt));
        assertEquals(0, bytes.refCnt());
        Object ordinary = fixture.make(Manager.class);
        fixture.call("connected", Connected.class, fixture.make(Connected.class, ordinary));
        assertFalse(fixture.type(Manager.class).getField("closed").getBoolean(ordinary));
        fixture.call("disconnected", Disconnected.class, fixture.make(Disconnected.class, ordinary));
        ByteBuf clientUpdate = Unpooled.wrappedBuffer(PatchSettings.original().encodePolicy());
        fixture.call("unexpectedClientPacket", ServerPacket.class, fixture.make(ServerPacket.class, manager,
                fixture.make(Packet.class, fixture.make(Buffer.class, clientUpdate), "ect_policy_v1")));
        assertTrue(fixture.type(Manager.class).getField("closed").getBoolean(manager));
        assertEquals(0, clientUpdate.refCnt());
        required.setBoolean(null, false);
        Object vanillaDispatcher = fixture.make(Dispatcher.class, fixture.make(Manager.class));
        fixture.call("handshake", CustomEvent.class, fixture.make(CustomEvent.class, fixture.make(Handshake.class, vanillaDispatcher)));
        assertFalse(fixture.type(Dispatcher.class).getField("rejected").getBoolean(vanillaDispatcher));
        Object oldServer = fixture.make(Manager.class), oldServerDispatcher = fixture.make(Dispatcher.class, oldServer);
        ((java.util.Map<String, String>) fixture.type(Dispatcher.class).getField("mods").get(oldServerDispatcher)).put("eternalconfluencetweaks", "0.4.9");
        fixture.call("connected", Connected.class, fixture.make(Connected.class, oldServer));
        assertTrue(fixture.type(Manager.class).getField("closed").getBoolean(oldServer));
        Object oldClientDispatcher = fixture.make(Dispatcher.class, fixture.make(Manager.class));
        ((java.util.Map<String, String>) fixture.type(Dispatcher.class).getField("mods").get(oldClientDispatcher)).put("eternalconfluencetweaks", "0.4.9");
        fixture.call("handshake", CustomEvent.class, fixture.make(CustomEvent.class, fixture.make(Handshake.class, oldClientDispatcher)));
        assertTrue(fixture.type(Dispatcher.class).getField("rejected").getBoolean(oldClientDispatcher));
    }
}
