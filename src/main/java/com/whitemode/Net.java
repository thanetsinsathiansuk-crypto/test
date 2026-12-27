package com.whitemode;

import com.whitemode.client.ClientState;
import com.whitemode.server.ServerEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Net {
    // client -> server codes
    public static final int ACCEPT_WHITE = 0, DECLINE_WHITE = 1, LEFT_DOWN = 2, LEFT_UP = 3, RIGHT_DOWN = 4, RIGHT_UP = 5,
            DASH_DOWN = 6, DASH_UP = 7, SPECIAL_DOWN = 8, SPECIAL_UP = 9, DIM_OVERWORLD = 10, DIM_NETHER = 11, DIM_END = 12,
            DASH_DIR = 13, Q_DOWN = 14, Q_UP = 15;
    // effect types
    public static final int FX_SLASH = 0, FX_THRUST = 1, FX_LASER = 2, FX_FLURRY = 3, FX_FLASH = 4, FX_DASH = 5,
            FX_TURN = 6, FX_GUARD = 7, FX_DEATH = 8, FX_PUNCH = 9, FX_STAB = 10, FX_NOVA = 11;
    // animation actions
    public static final int IDLE = 0, AIM = 1, R_CHARGE = 2, R_LOCK = 3, GRAB = 4;

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(WhiteMode.ID, name));
    }

    public record Input(int code, Vec3 vec) implements CustomPacketPayload {
        public Input(int code) { this(code, Vec3.ZERO); }
        public static final Type<Input> TYPE = Net.type("input");
        static final StreamCodec<FriendlyByteBuf, Input> CODEC = StreamCodec.of(
                (b, v) -> { b.writeVarInt(v.code); b.writeVec3(v.vec); }, b -> new Input(b.readVarInt(), b.readVec3()));
        @Override public Type<Input> type() { return TYPE; }
    }

    public record State(UUID id, boolean white, boolean offer, int ticksLeft, int shield, int action, boolean dashing,
                        int specialCooldown, boolean frozen, boolean locked, Vec3 lockPos) implements CustomPacketPayload {
        public static final Type<State> TYPE = Net.type("state");
        static final StreamCodec<FriendlyByteBuf, State> CODEC = StreamCodec.of((b, v) -> {
            b.writeUUID(v.id); b.writeBoolean(v.white); b.writeBoolean(v.offer); b.writeVarInt(v.ticksLeft);
            b.writeVarInt(v.shield); b.writeVarInt(v.action); b.writeBoolean(v.dashing); b.writeVarInt(v.specialCooldown);
            b.writeBoolean(v.frozen); b.writeBoolean(v.locked); b.writeVec3(v.lockPos);
        }, b -> new State(b.readUUID(), b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readVarInt(),
                b.readVarInt(), b.readBoolean(), b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readVec3()));
        @Override public Type<State> type() { return TYPE; }
    }

    public record Fx(int kind, UUID who, Vec3 origin, List<Vec3> dirs, float size) implements CustomPacketPayload {
        public static final Type<Fx> TYPE = Net.type("fx");
        static final StreamCodec<FriendlyByteBuf, Fx> CODEC = StreamCodec.of((b, v) -> {
            b.writeVarInt(v.kind); b.writeUUID(v.who); b.writeVec3(v.origin);
            b.writeVarInt(v.dirs.size()); v.dirs.forEach(b::writeVec3); b.writeFloat(v.size);
        }, b -> {
            int kind = b.readVarInt();
            UUID who = b.readUUID();
            Vec3 o = b.readVec3();
            int n = b.readVarInt();
            List<Vec3> d = new ArrayList<>();
            for (int i = 0; i < n; i++) d.add(b.readVec3());
            return new Fx(kind, who, o, d, b.readFloat());
        });
        @Override public Type<Fx> type() { return TYPE; }
    }

    /** type: 0 passive, 1 neutral, 2 hostile, 3 player */
    public record Dot(int entity, Vec3 pos, int type) {}

    public record Radar(List<Dot> dots) implements CustomPacketPayload {
        public static final Type<Radar> TYPE = Net.type("radar");
        static final StreamCodec<FriendlyByteBuf, Radar> CODEC = StreamCodec.of((b, v) -> {
            b.writeVarInt(v.dots.size());
            for (Dot d : v.dots) { b.writeVarInt(d.entity); b.writeVec3(d.pos); b.writeVarInt(d.type); }
        }, b -> {
            int n = b.readVarInt();
            List<Dot> l = new ArrayList<>();
            for (int i = 0; i < n; i++) l.add(new Dot(b.readVarInt(), b.readVec3(), b.readVarInt()));
            return new Radar(l);
        });
        @Override public Type<Radar> type() { return TYPE; }
    }

    public record Guard(UUID id, boolean back) implements CustomPacketPayload {
        public static final Type<Guard> TYPE = Net.type("guard");
        static final StreamCodec<FriendlyByteBuf, Guard> CODEC = StreamCodec.of(
                (b, v) -> { b.writeUUID(v.id); b.writeBoolean(v.back); }, b -> new Guard(b.readUUID(), b.readBoolean()));
        @Override public Type<Guard> type() { return TYPE; }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("2");
        r.playToServer(Input.TYPE, Input.CODEC, (p, ctx) -> ServerEvents.input((ServerPlayer) ctx.player(), p.code(), p.vec()));
        r.playToClient(State.TYPE, State.CODEC, (p, ctx) -> ClientState.onState(p));
        r.playToClient(Fx.TYPE, Fx.CODEC, (p, ctx) -> ClientState.onFx(p));
        r.playToClient(Radar.TYPE, Radar.CODEC, (p, ctx) -> ClientState.onRadar(p));
        r.playToClient(Guard.TYPE, Guard.CODEC, (p, ctx) -> ClientState.onGuard(p));
    }
}
