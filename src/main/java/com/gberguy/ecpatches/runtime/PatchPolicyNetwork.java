package com.gberguy.ecpatches.runtime;

import com.gberguy.ecpatches.core.PatchId;
import com.gberguy.ecpatches.core.PatchSettings;
import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLEventChannel;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.network.NetworkHandshakeEstablished;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.internal.FMLProxyPacket;
import net.minecraftforge.fml.common.network.handshake.NetworkDispatcher;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;

public final class PatchPolicyNetwork {
    private static final String CHANNEL = "ect_policy_v1";
    private static volatile byte[] serverPolicy;
    private static volatile boolean required;
    private static boolean installed;
    private final Set<NetworkManager> supportedClients = Collections.newSetFromMap(Collections.synchronizedMap(new WeakHashMap<NetworkManager, Boolean>()));

    private PatchPolicyNetwork() { }

    public static synchronized void initialize() {
        if (installed) return;
        FMLEventChannel channel = NetworkRegistry.INSTANCE.newEventDrivenChannel(CHANNEL);
        PatchPolicyNetwork events = new PatchPolicyNetwork();
        channel.register(events);
        MinecraftForge.EVENT_BUS.register(events);
        installed = true;
    }

    public static void startServer() {
        PatchSettings settings = PatchSettings.current();
        serverPolicy = settings.encodePolicy();
        required = requiresClient(settings, Loader::isModLoaded);
    }

    static boolean requiresClient(PatchSettings settings, Predicate<String> installed) {
        for (PatchId id : PatchId.values()) if (id.requiresClientPolicy() && settings.enabled(id)
                && (id.modId.equals("minecraft") || installed.test(id.modId))) return true;
        return false;
    }

    public static void stopServer() { serverPolicy = null; required = false; }

    @SubscribeEvent
    public void registration(FMLNetworkEvent.CustomPacketRegistrationEvent<?> event) {
        if (!event.getOperation().equals("REGISTER")) return;
        boolean supported = event.getRegistrations().contains(CHANNEL);
        if (event.getSide() == Side.CLIENT) PatchPolicyHooks.CLIENT.observe(event.getManager(), supported);
        else if (supported) supportedClients.add(event.getManager());
    }

    @SubscribeEvent
    public void handshake(FMLNetworkEvent.CustomNetworkEvent event) {
        if (!(event.getWrappedEvent() instanceof NetworkHandshakeEstablished)) return;
        NetworkHandshakeEstablished handshake = (NetworkHandshakeEstablished) event.getWrappedEvent();
        if (handshake.side != Side.SERVER) return;
        byte[] policy = serverPolicy;
        if (policy == null) {
            handshake.dispatcher.rejectHandshake("ECT server settings are not ready.");
            return;
        }
        boolean supported = supportedClients.contains(handshake.dispatcher.manager);
        boolean oldClient = handshake.dispatcher.getModList() != null
                && handshake.dispatcher.getModList().containsKey("eternalconfluencetweaks");
        if (!supported && (required || oldClient)) {
            handshake.dispatcher.rejectHandshake("This server requires ECT with server settings synchronization.");
            return;
        }
        if (supported) handshake.dispatcher.sendProxy(new FMLProxyPacket(new PacketBuffer(Unpooled.wrappedBuffer(policy)), CHANNEL));
    }

    @SubscribeEvent
    public void receive(FMLNetworkEvent.ClientCustomPacketEvent event) {
        try {
            int length = event.getPacket().payload().readableBytes();
            if (length < 22 || length > 8192) throw new IllegalArgumentException("Invalid ECT settings packet size");
            byte[] bytes = new byte[length];
            event.getPacket().payload().readBytes(bytes);
            PatchSettings policy = PatchSettings.decodePolicy(bytes);
            if (!PatchPolicyHooks.CLIENT.accept(event.getManager(), policy)) throw new IllegalArgumentException("Unexpected or stale ECT settings packet");
            LogManager.getLogger("EternalConfluenceTweaks").info("Using server ECT settings for all shared fixes; client-only preferences remain local");
        } catch (IllegalArgumentException error) {
            close(event.getManager(), "ECT settings synchronization failed: " + error.getMessage());
        } finally {
            event.getPacket().payload().release();
        }
    }

    @SubscribeEvent
    public void connected(FMLNetworkEvent.ClientConnectedToServerEvent event) {
        PatchPolicyHooks.CLIENT.observe(event.getManager(), false);
        if (PatchPolicyHooks.CLIENT.waiting(event.getManager())) close(event.getManager(), "Server did not supply ECT settings before login.");
        else if (!PatchPolicyHooks.CLIENT.received(event.getManager())) {
            NetworkDispatcher dispatcher = NetworkDispatcher.get(event.getManager());
            if (dispatcher != null && dispatcher.getModList() != null && dispatcher.getModList().containsKey("eternalconfluencetweaks")) {
                close(event.getManager(), "The server has an older ECT without settings synchronization. Update ECT on the server.");
            }
        }
    }

    @SubscribeEvent
    public void disconnected(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        PatchPolicyHooks.CLIENT.end(event.getManager());
    }

    @SubscribeEvent
    public void serverDisconnected(FMLNetworkEvent.ServerDisconnectionFromClientEvent event) {
        supportedClients.remove(event.getManager());
    }

    @SubscribeEvent
    public void unexpectedClientPacket(FMLNetworkEvent.ServerCustomPacketEvent event) {
        event.getPacket().payload().release();
        close(event.getManager(), "ECT settings are server-authoritative; client policy updates are not accepted.");
    }

    private static void close(NetworkManager manager, String message) {
        LogManager.getLogger("EternalConfluenceTweaks").error(message);
        manager.closeChannel(new TextComponentString(message));
        PatchPolicyHooks.CLIENT.end(manager);
    }
}
