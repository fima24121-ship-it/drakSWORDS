package dev.darkkatana;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.LiteralText;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.*;

/**
 * Katana of Darkness V2 combat engine.
 *
 * Server-authoritative state machine. Client code is only responsible for input,
 * rendering and animation; damage, movement abilities and projectile collisions
 * are resolved here. Packet ids intentionally match Fx so this engine can be
 * introduced without making visual effects depend on server internals.
 */
final class Game {
    private static final int SHADOW = 0, SKILL = 1, ORBS = 2, TOGGLE = 3, PRIMARY = 4, INPUT = 5;
    private static final int GUN_F = 6, ULTIMATE = 7;
    private static final int CD_SLASH = 0, CD_ORBS = 1, CD_COINS = 2, CD_SHOT = 3;
    private static final int[] BASE_CD = {7, 240, 6, 20};
    private static final float MELEE_DAMAGE = 11f, DASH_DAMAGE = 18f, SHOT_DAMAGE = 5f;
    private static final float ORB_TOUCH_DAMAGE = 3f, ORB_BLAST_DAMAGE = 24f;
    private static final UUID SHADOW_SPEED = UUID.fromString("5b1f0c3e-2a77-4f43-9d7e-61c0a1f6b9d2");
    private static final Random RANDOM = new Random();
    private static final Map<UUID, State> STATES = new HashMap<>();
    private static int nextVisualId = 1;

    private static final class Orb {
        final int id = nextVisualId++;
        double angle;
        Vec3d position = Vec3d.ZERO;
        Vec3d direction = Vec3d.ZERO;
        double travelled;
        boolean launched;
        int life = 600;
    }

    private static final class Coin {
        final int id = nextVisualId++;
        Vec3d position;
        Vec3d velocity;
        boolean landed;
        int age;
    }

    private static final class State {
        boolean shadowMode, shadowRun, orbPacketSent, coinPacketSent;
        int movementBits, previousBits, missingInputTicks, runChargeTicks, lungeCooldown;
        int windupTicks, recoveryTicks, comboStep, comboWindow, ultimateCooldown;
        int coinCharges = 3, coinRechargeTicks;
        float damageScale = 1f, cooldownScale = 1f;
        final int[] cooldowns = new int[4];
        final List<Orb> orbs = new ArrayList<>();
        final List<Coin> coins = new ArrayList<>();
        final Map<Integer, Integer> touchCooldown = new HashMap<>();
        Vec3d lastLungeDirection = new Vec3d(0, 0, 1);
    }

    private static State state(ServerPlayerEntity player) {
        return STATES.computeIfAbsent(player.getUuid(), id -> new State());
    }

    static void configure(ServerPlayerEntity player, float damage, float cooldown) {
        State s = state(player);
        s.damageScale = damage;
        s.cooldownScale = cooldown;
    }

    static void leave(ServerPlayerEntity player) {
        State s = STATES.remove(player.getUuid());
        if (s != null) restoreShadowRun(player, s, false);
    }

    static void stop() {
        STATES.clear();
    }

    static void act(ServerPlayerEntity player, int action, int argument) {
        if (!player.isAlive() || player.isSpectator()
                || !player.getMainHandStack().isOf(DarkKatana.KATANA)) return;
        State s = state(player);
        boolean katana = DarkKatana.katanaMode(player.getMainHandStack());

        switch (action) {
            case SHADOW -> toggleShadow(player, s, katana);
            case SKILL -> useF(player, s, katana);
            case ORBS -> summonOrbs(player, s, katana);
            case TOGGLE -> toggleWeaponMode(player, s, katana);
            case PRIMARY -> primary(player, s, katana);
            case INPUT -> updateMovementInput(s, argument);
            case GUN_F -> {
                if (katana) useShadowBurst(player, s);
            }
            case ULTIMATE -> useUltimate(player, s, katana);
            default -> { }
        }
    }

    private static int cooldown(State s, int index) {
        return Math.max(0, Math.round(BASE_CD[index] * s.cooldownScale));
    }

    private static void toggleShadow(ServerPlayerEntity p, State s, boolean katana) {
        if (!katana) { message(p, "Переключись в режим катаны"); return; }
        s.shadowMode = !s.shadowMode;
        if (!s.shadowMode) {
            restoreShadowRun(p, s, false);
            s.movementBits = s.previousBits = 0;
        }
        sound(p, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.75f);
    }

    private static void toggleWeaponMode(ServerPlayerEntity p, State s, boolean katana) {
        p.getMainHandStack().getOrCreateNbt().putBoolean("katana", !katana);
        if (katana) {
            s.shadowMode = false;
            restoreShadowRun(p, s, false);
            s.orbs.clear();
            s.windupTicks = 0;
        }
        sound(p, SoundEvents.BLOCK_IRON_TRAPDOOR_CLOSE, 1.25f);
    }

    private static void useF(ServerPlayerEntity p, State s, boolean katana) {
        if (katana) {
            if (s.windupTicks > 0 || s.cooldowns[CD_SLASH] > 0) return;
            s.windupTicks = 20;
            s.cooldowns[CD_SLASH] = Math.round(42 * s.cooldownScale);
            pose(p, 7, 20);
            sound(p, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 0.7f);
        } else {
            if (s.cooldowns[CD_COINS] > 0 || s.coinCharges <= 0) return;
            s.coinCharges--;
            s.cooldowns[CD_COINS] = cooldown(s, CD_COINS);
            tossCoins(p, s);
        }
    }

    private static void summonOrbs(ServerPlayerEntity p, State s, boolean katana) {
        if (!katana || s.cooldowns[CD_ORBS] > 0) return;
        s.cooldowns[CD_ORBS] = cooldown(s, CD_ORBS);
        s.orbs.clear();
        for (int i = 0; i < 3; i++) {
            Orb orb = new Orb();
            orb.angle = Math.PI * 2 * i / 3;
            s.orbs.add(orb);
        }
        sound(p, SoundEvents.BLOCK_BEACON_ACTIVATE, 0.65f);
    }

    private static void primary(ServerPlayerEntity p, State s, boolean katana) {
        if (katana) {
            if (launchOrb(p, s)) return;
            melee(p, s);
        } else {
            shoot(p, s);
        }
    }

    private static void updateMovementInput(State s, int bits) {
        s.movementBits = bits & 15;
        s.missingInputTicks = 0;
    }

    private static void useShadowBurst(ServerPlayerEntity p, State s) {
        if (!s.shadowMode || s.shadowRun) return;
        Vec3d direction = p.getRotationVector().normalize();
        Vec3d from = p.getPos();
        Vec3d to = safeDestination(p, from, direction, 1.0);
        p.networkHandler.requestTeleport(to.x, to.y, to.z, p.getYaw(), p.getPitch());
        p.velocityModified = true;
        s.lastLungeDirection = direction;
        sendLunge((ServerWorld) p.world, from, direction);
        sound(p, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 0.9f);
    }

    private static void useUltimate(ServerPlayerEntity p, State s, boolean katana) {
        if (!katana || s.ultimateCooldown > 0) return;
        s.ultimateCooldown = Math.round(600 * s.cooldownScale);
        ServerWorld world = (ServerWorld) p.world;
        Vec3d center = p.getPos().add(p.getRotationVector().multiply(7)).add(0, 1.5, 0);
        world.playSound(null, center.x, center.y, center.z, SoundEvents.ENTITY_WITHER_SPAWN,
                SoundCategory.PLAYERS, 1.4f, 0.65f);
        for (Entity entity : world.getOtherEntities(p, new Box(center, center).expand(12), Game::isLiving)) {
            if (entity instanceof LivingEntity living && living != p) {
                double distance = entity.getPos().distanceTo(center);
                damage(p, s, entity, (float) (36 * Math.max(0.25, 1 - distance / 15)));
                living.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS, 60, 1, false, true));
                Vec3d pull = center.subtract(entity.getPos()).normalize();
                entity.addVelocity(pull.x * 0.65, 0.25, pull.z * 0.65);
                entity.velocityModified = true;
            }
        }
        world.spawnParticles(net.minecraft.particle.ParticleTypes.SOUL, center.x, center.y, center.z, 65, 3, 2, 3, 0.06);
        world.spawnParticles(net.minecraft.particle.ParticleTypes.LARGE_SMOKE, center.x, center.y, center.z, 45, 2, 1.5, 2, 0.04);
        world.spawnParticles(net.minecraft.particle.ParticleTypes.EXPLOSION, center.x, center.y, center.z, 1, 0, 0, 0, 0);
    }

    static void tick(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            State s = state(player);
            tickCooldowns(s);
            boolean holding = player.isAlive() && player.getMainHandStack().isOf(DarkKatana.KATANA);
            if (!holding) {
                s.shadowMode = false;
                s.windupTicks = 0;
                restoreShadowRun(player, s, false);
                clearTransient(player, s);
                syncFlags(player, s);
                continue;
            }

            if (s.windupTicks > 0 && --s.windupTicks == 0) dashSlash(player, s);
            if (s.recoveryTicks > 0) s.recoveryTicks--;
            if (s.comboWindow > 0 && --s.comboWindow == 0) s.comboStep = 0;
            if (s.ultimateCooldown > 0) s.ultimateCooldown--;

            if (s.coinCharges < 3 && ++s.coinRechargeTicks >= Math.max(1, Math.round(100 * s.cooldownScale))) {
                s.coinCharges++;
                s.coinRechargeTicks = 0;
            }
            if (s.shadowMode) tickShadow(player, s);
            tickOrbs(player, s);
            tickCoins(player, s);
            syncFlags(player, s);
            syncHud(player, s);
        }
    }

    /** Remove client-side ability visuals when the weapon is no longer held. */
    private static void clearTransient(ServerPlayerEntity p, State s) {
        ServerWorld world = (ServerWorld) p.world;
        if (!s.orbs.isEmpty() || s.orbPacketSent) {
            s.orbs.clear();
            PacketByteBuf buf = packet(5);
            buf.writeInt(0);
            send(world, p.getPos(), buf, 128);
            s.orbPacketSent = false;
        }
        if (!s.coins.isEmpty() || s.coinPacketSent) {
            s.coins.clear();
            PacketByteBuf buf = packet(7);
            buf.writeInt(0);
            send(world, p.getPos(), buf, 96);
            s.coinPacketSent = false;
        }
    }

    private static void tickCooldowns(State s) {
        for (int i = 0; i < s.cooldowns.length; i++) if (s.cooldowns[i] > 0) s.cooldowns[i]--;
        s.touchCooldown.replaceAll((id, ticks) -> ticks - 1);
        s.touchCooldown.values().removeIf(ticks -> ticks <= 0);
    }

    private static void tickShadow(ServerPlayerEntity p, State s) {
        if (s.lungeCooldown > 0) s.lungeCooldown--;
        int pressed = s.movementBits & ~s.previousBits;
        if (pressed != 0 && s.lungeCooldown == 0) {
            Vec3d dir = movementDirection(p, s.movementBits);
            Vec3d from = p.getPos();
            Vec3d to = safeDestination(p, from, dir, 1.0);
            p.networkHandler.requestTeleport(to.x, to.y, to.z, p.getYaw(), p.getPitch());
            s.lastLungeDirection = dir;
            s.lungeCooldown = 10;
            sendLunge((ServerWorld) p.world, from, dir);
        }

        if (s.movementBits != 0) {
            s.runChargeTicks++;
            if (!s.shadowRun && s.runChargeTicks >= 8) startShadowRun(p, s);
        } else {
            if (s.shadowRun) restoreShadowRun(p, s, true);
            s.runChargeTicks = 0;
        }
        s.previousBits = s.movementBits;
        if (++s.missingInputTicks > 8) s.movementBits = 0;

        if (s.shadowRun) {
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.INVISIBILITY, 5, 0, false, false));
            p.fallDistance = 0;
            p.setVelocity(p.getVelocity().multiply(1.0, 0.0, 1.0));
            p.velocityModified = true;
            if (p.age % 4 == 0) spawnShadowCopies(p);
        }
    }

    private static Vec3d movementDirection(ServerPlayerEntity p, int bits) {
        Vec3d forward = Vec3d.fromPolar(0, p.getYaw());
        Vec3d right = Vec3d.fromPolar(0, p.getYaw() + 90);
        Vec3d direction = Vec3d.ZERO;
        if ((bits & 1) != 0) direction = direction.add(forward);
        if ((bits & 2) != 0) direction = direction.subtract(forward);
        if ((bits & 4) != 0) direction = direction.subtract(right);
        if ((bits & 8) != 0) direction = direction.add(right);
        return direction.lengthSquared() < 0.001 ? forward : direction.normalize();
    }

    private static Vec3d safeDestination(ServerPlayerEntity p, Vec3d from, Vec3d direction, double distance) {
        ServerWorld world = (ServerWorld) p.world;
        Vec3d result = from;
        for (double step = 0.2; step <= distance; step += 0.2) {
            Vec3d candidate = from.add(direction.multiply(step));
            BlockPos feet = new BlockPos(candidate.x, candidate.y, candidate.z);
            if (!world.getBlockState(feet).getCollisionShape(world, feet).isEmpty()
                    || !world.getBlockState(feet.up()).getCollisionShape(world, feet.up()).isEmpty()) break;
            result = candidate;
        }
        return result;
    }

    private static void startShadowRun(ServerPlayerEntity p, State s) {
        s.shadowRun = true;
        EntityAttributeInstance speed = p.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(SHADOW_SPEED) == null) {
            speed.addTemporaryModifier(new EntityAttributeModifier(SHADOW_SPEED, "darkness shadow sprint",
                    1.0, EntityAttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        p.setInvulnerable(true);
        p.addStatusEffect(new StatusEffectInstance(StatusEffects.INVISIBILITY, 5, 0, false, false));
        sound(p, SoundEvents.ENTITY_ENDERMAN_TELEPORT, 1.4f);
    }

    private static void restoreShadowRun(ServerPlayerEntity p, State s, boolean finalLunge) {
        if (!s.shadowRun) return;
        s.shadowRun = false;
        s.runChargeTicks = 0;
        EntityAttributeInstance speed = p.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(SHADOW_SPEED);
        p.removeStatusEffect(StatusEffects.INVISIBILITY);
        if (!p.isCreative()) p.setInvulnerable(false);
        if (finalLunge && p.isAlive()) {
            Vec3d from = p.getPos();
            Vec3d to = safeDestination(p, from, s.lastLungeDirection, 1.0);
            p.networkHandler.requestTeleport(to.x, to.y, to.z, p.getYaw(), p.getPitch());
            sendLunge((ServerWorld) p.world, from, s.lastLungeDirection);
        }
    }

    private static void spawnShadowCopies(ServerPlayerEntity p) {
        PacketByteBuf buf = packet(3);
        buf.writeInt(p.getId());
        buf.writeInt(3);
        for (int i = 0; i < 3; i++) {
            double angle = RANDOM.nextDouble() * Math.PI * 2;
            double radius = 2 + RANDOM.nextDouble() * 10;
            write(buf, p.getPos().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
            buf.writeFloat(RANDOM.nextFloat() * 360f);
        }
        send((ServerWorld) p.world, p.getPos(), buf, 96);
    }

    private static void dashSlash(ServerPlayerEntity p, State s) {
        ServerWorld world = (ServerWorld) p.world;
        Vec3d direction = Vec3d.fromPolar(0, p.getYaw()).normalize();
        Vec3d from = p.getPos();
        Vec3d to = safeDestination(p, from, direction, 1.0);
        for (Entity entity : world.getOtherEntities(p, new Box(from, to).expand(2.0), Game::isLiving)) {
            Vec3d offset = entity.getBoundingBox().getCenter().subtract(from);
            double forward = clamp(offset.dotProduct(direction), 0, 1.5);
            if (offset.subtract(direction.multiply(forward)).length() <= 2.0) {
                damage(p, s, entity, DASH_DAMAGE);
                entity.addVelocity(direction.x * 0.55, 0.16, direction.z * 0.55);
                entity.velocityModified = true;
            }
        }
        p.networkHandler.requestTeleport(to.x, to.y, to.z, p.getYaw(), p.getPitch());
        s.recoveryTicks = 12;
        PacketByteBuf fx = packet(4);
        write(fx, from.add(0, 1, 0));
        write(fx, to.add(direction.multiply(1.5)).add(0, 1, 0));
        send(world, from, fx, 96);
        pose(p, 8, 12);
        sound(p, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.25f);
        world.spawnParticles(net.minecraft.particle.ParticleTypes.SWEEP_ATTACK,
                to.x, to.y + 1, to.z, 4, 0.4, 0.5, 0.4, 0);
        world.spawnParticles(net.minecraft.particle.ParticleTypes.LARGE_SMOKE,
                from.x, from.y + 1, from.z, 14, 0.6, 0.6, 0.6, 0.025);
    }

    private static void melee(ServerPlayerEntity p, State s) {
        if (s.cooldowns[CD_SLASH] > 0 || s.recoveryTicks > 0) return;
        int step = s.comboStep;
        s.comboStep = (step + 1) % 3;
        s.comboWindow = 22;
        boolean thrust = step == 2;
        s.cooldowns[CD_SLASH] = Math.round((thrust ? 17 : 7) * s.cooldownScale);
        ServerWorld world = (ServerWorld) p.world;
        Vec3d look = p.getRotationVector().normalize();
        double reach = thrust ? 3.2 : 2.6;
        List<Entity> targets = new ArrayList<>(world.getOtherEntities(p,
                p.getBoundingBox().expand(reach), e -> isLiving(e)
                        && e.squaredDistanceTo(p) <= reach * reach
                        && e.getBoundingBox().getCenter().subtract(p.getEyePos()).normalize().dotProduct(look) > 0.15));
        targets.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(p)));
        int maxTargets = thrust ? 3 : 2;
        for (int i = 0; i < Math.min(maxTargets, targets.size()); i++) {
            Entity target = targets.get(i);
            damage(p, s, target, thrust ? 16f : MELEE_DAMAGE);
            Vec3d push = Vec3d.fromPolar(0, p.getYaw()).multiply(thrust ? 0.75 : 0.35);
            target.addVelocity(push.x, thrust ? 0.28 : 0.12, push.z);
            target.velocityModified = true;
            world.spawnParticles(net.minecraft.particle.ParticleTypes.CRIT,
                    target.getX(), target.getBodyY(0.55), target.getZ(), 12, 0.25, 0.35, 0.25, 0.18);
            world.spawnParticles(net.minecraft.particle.ParticleTypes.SMOKE,
                    target.getX(), target.getBodyY(0.5), target.getZ(), 8, 0.25, 0.3, 0.25, 0.03);
        }
        PacketByteBuf fx = packet(9);
        write(fx, p.getEyePos().add(look.multiply(0.8)));
        write(fx, look);
        fx.writeInt(p.getId());
        fx.writeInt(step);
        send(world, p.getPos(), fx, 96);
        pose(p, 3 + step, thrust ? 10 : 7);
        p.swingHand(Hand.MAIN_HAND, true);
        sound(p, SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, thrust ? 1.25f : 0.9f + step * 0.15f);
        if (!targets.isEmpty()) sound(p, SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, 0.85f);
    }

    private static boolean launchOrb(ServerPlayerEntity p, State s) {
        Vec3d eye = p.getEyePos(), look = p.getRotationVector();
        Orb selected = null;
        double bestDot = 0.80;
        for (Orb orb : s.orbs) {
            if (orb.launched) continue;
            Vec3d relative = orb.position.subtract(eye);
            double distance = relative.length();
            if (distance < 0.3 || distance > 7) continue;
            double dot = relative.normalize().dotProduct(look);
            if (dot > bestDot) { bestDot = dot; selected = orb; }
        }
        if (selected == null) return false;
        selected.launched = true;
        selected.direction = look.normalize();
        selected.travelled = 0;
        sound(p, SoundEvents.ENTITY_BLAZE_SHOOT, 0.7f);
        p.swingHand(Hand.MAIN_HAND, true);
        return true;
    }

    private static void tickOrbs(ServerPlayerEntity p, State s) {
        ServerWorld world = (ServerWorld) p.world;
        for (Iterator<Orb> iterator = s.orbs.iterator(); iterator.hasNext();) {
            Orb orb = iterator.next();
            if (--orb.life <= 0) { iterator.remove(); continue; }
            if (!orb.launched) {
                orb.angle += 0.055;
                Vec3d center = p.getPos().add(0, 1.45, 0);
                orb.position = center.add(Math.cos(orb.angle) * 1.5,
                        Math.sin(orb.angle * 1.5) * 0.18, Math.sin(orb.angle) * 1.5);
                for (Entity entity : world.getOtherEntities(p,
                        new Box(orb.position, orb.position).expand(0.38), Game::isLiving)) {
                    if (!s.touchCooldown.containsKey(entity.getId())) {
                        s.touchCooldown.put(entity.getId(), 12);
                        damage(p, s, entity, ORB_TOUCH_DAMAGE);
                    }
                }
            } else {
                boolean impact = false;
                for (int step = 0; step < 3 && !impact; step++) {
                    orb.position = orb.position.add(orb.direction.multiply(0.83));
                    orb.travelled += 0.83;
                    BlockPos block = new BlockPos(orb.position);
                    if (!world.getBlockState(block).getCollisionShape(world, block).isEmpty()) impact = true;
                    for (Entity entity : world.getOtherEntities(p,
                            new Box(orb.position, orb.position).expand(0.55), Game::isLiving)) {
                        damage(p, s, entity, ORB_BLAST_DAMAGE * 0.65f);
                        impact = true;
                        break;
                    }
                    if (orb.travelled >= 50) impact = true;
                }
                if (impact) {
                    explodeOrb(p, s, orb.position);
                    iterator.remove();
                }
            }
        }
        if (!s.orbs.isEmpty() || s.orbPacketSent) {
            PacketByteBuf buf = packet(5);
            buf.writeInt(s.orbs.size());
            for (Orb orb : s.orbs) {
                buf.writeInt(orb.id);
                write(buf, orb.position);
                buf.writeBoolean(orb.launched);
            }
            send(world, p.getPos(), buf, 128);
            s.orbPacketSent = !s.orbs.isEmpty();
        }
    }

    private static void explodeOrb(ServerPlayerEntity p, State s, Vec3d center) {
        ServerWorld world = (ServerWorld) p.world;
        for (Entity entity : world.getOtherEntities(p,
                new Box(center, center).expand(4.5), Game::isLiving)) {
            double distance = entity.getPos().distanceTo(center);
            if (distance <= 4.5) {
                damage(p, s, entity, ORB_BLAST_DAMAGE * (float) Math.max(0.25, 1 - distance / 5));
                Vec3d away = entity.getPos().subtract(center).normalize();
                entity.addVelocity(away.x * 0.8, 0.35, away.z * 0.8);
                entity.velocityModified = true;
            }
        }
        world.spawnParticles(net.minecraft.particle.ParticleTypes.LARGE_SMOKE,
                center.x, center.y, center.z, 42, 1.2, 1.0, 1.2, 0.05);
        world.spawnParticles(net.minecraft.particle.ParticleTypes.SOUL_FIRE_FLAME,
                center.x, center.y, center.z, 24, 0.9, 0.8, 0.9, 0.025);
        world.playSound(null, center.x, center.y, center.z,
                SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 1.15f, 0.7f);
        PacketByteBuf fx = packet(6);
        write(fx, center);
        fx.writeInt(0);
        send(world, center, fx, 128);
    }

    private static void tossCoins(ServerPlayerEntity p, State s) {
        Vec3d eye = p.getEyePos();
        Vec3d forward = p.getRotationVector().normalize();
        Vec3d right = Vec3d.fromPolar(0, p.getYaw() + 90);
        for (int i = 0; i < 3; i++) {
            Coin coin = new Coin();
            double spread = (i - 1) * 0.16;
            coin.position = eye.add(0, -0.15, 0).add(forward.multiply(0.55)).add(right.multiply(spread));
            coin.velocity = forward.multiply(0.24 + i * 0.03)
                    .add(right.multiply(spread)).add(0, 0.38 + (1 - Math.abs(i - 1) * 0.08) * 0.12, 0);
            s.coins.add(coin);
        }
        pose(p, 6, 10);
        sound(p, SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.5f);
    }

    private static void tickCoins(ServerPlayerEntity p, State s) {
        ServerWorld world = (ServerWorld) p.world;
        for (Iterator<Coin> iterator = s.coins.iterator(); iterator.hasNext();) {
            Coin coin = iterator.next();
            coin.age++;
            if (!coin.landed) {
                coin.velocity = coin.velocity.add(0, -0.025, 0).multiply(0.99);
                coin.position = coin.position.add(coin.velocity);
                BlockPos block = new BlockPos(coin.position);
                if (!world.getBlockState(block).getCollisionShape(world, block).isEmpty()) {
                    coin.landed = true;
                    coin.age = 0;
                    coin.velocity = Vec3d.ZERO;
                    coin.position = new Vec3d(coin.position.x, block.getY() + 1.04, coin.position.z);
                }
            }
            if (coin.landed ? coin.age > 100 : coin.age > 200) iterator.remove();
        }
        if (!s.coins.isEmpty() || s.coinPacketSent) {
            PacketByteBuf buf = packet(7);
            buf.writeInt(s.coins.size());
            for (Coin coin : s.coins) {
                buf.writeInt(coin.id);
                write(buf, coin.position);
                buf.writeFloat(coin.landed ? Math.max(0, 1 - (coin.age - 60) / 40f) : 1f);
                buf.writeBoolean(coin.landed);
            }
            send(world, p.getPos(), buf, 96);
            s.coinPacketSent = !s.coins.isEmpty();
        }
    }

    private static void shoot(ServerPlayerEntity p, State s) {
        if (s.cooldowns[CD_SHOT] > 0) return;
        s.cooldowns[CD_SHOT] = cooldown(s, CD_SHOT);
        ServerWorld world = (ServerWorld) p.world;
        Vec3d eye = p.getEyePos(), look = p.getRotationVector().normalize();
        Coin selected = null;
        double bestDistance = 1.45;
        int airborne = 0;
        for (Coin coin : s.coins) {
            if (coin.landed) continue;
            airborne++;
            Vec3d relative = coin.position.subtract(eye);
            double along = relative.dotProduct(look);
            if (along < 0.4 || along > 60) continue;
            double perpendicular = relative.subtract(look.multiply(along)).length();
            if (perpendicular < bestDistance) { bestDistance = perpendicular; selected = coin; }
        }

        Vec3d muzzle = eye.add(look.multiply(0.85)).add(Vec3d.fromPolar(0, p.getYaw() + 90).multiply(0.24));
        List<Vec3d> beamPoints = new ArrayList<>();
        beamPoints.add(muzzle);
        float beamSize = 0.18f;

        if (selected == null) {
            Vec3d end = eye.add(look.multiply(45));
            Entity target = rayTarget(p, eye, end);
            if (target != null) {
                end = target.getBoundingBox().getCenter();
                damage(p, s, target, SHOT_DAMAGE);
            }
            beamPoints.add(end);
        } else {
            List<Coin> chain = new ArrayList<>();
            Coin current = selected;
            Set<Coin> visited = new HashSet<>();
            while (current != null && visited.add(current)) {
                chain.add(current);
                Coin next = null;
                double nearest = Double.MAX_VALUE;
                for (Coin candidate : s.coins) {
                    if (candidate.landed || visited.contains(candidate)) continue;
                    double distance = candidate.position.squaredDistanceTo(current.position);
                    if (distance < nearest) { nearest = distance; next = candidate; }
                }
                current = next;
            }
            int count = chain.size();
            beamSize = count >= 9 ? 1.0f : count >= 6 ? 0.58f : 0.3f;
            Vec3d last = muzzle;
            for (Coin coin : chain) {
                beamPoints.add(coin.position);
                last = coin.position;
                world.playSound(null, last.x, last.y, last.z,
                        SoundEvents.BLOCK_NOTE_BLOCK_CHIME, SoundCategory.PLAYERS, 1.1f, 1.0f + count * 0.04f);
            }
            Vec3d direction = look;
            Entity target = nearestLiving(p, last, 32);
            Vec3d end;
            if (target != null) {
                end = target.getBoundingBox().getCenter();
                direction = end.subtract(last).normalize();
                damage(p, s, target, count >= 9 ? 42f : count >= 6 ? 22f : 9f);
                if (count >= 6) {
                    target.addVelocity(direction.x * 0.9, 0.22, direction.z * 0.9);
                    target.velocityModified = true;
                }
            } else {
                double angle = RANDOM.nextDouble() * Math.PI * 2;
                direction = new Vec3d(Math.cos(angle), RANDOM.nextDouble() * 0.3, Math.sin(angle)).normalize();
                if (direction.dotProduct(p.getPos().subtract(last).normalize()) > 0.2) direction = direction.multiply(-1);
                end = last.add(direction.multiply(35));
            }
            // Coins ricochet in sequence instead of all drifting away from the muzzle.
            for (int i = 0; i < chain.size(); i++) {
                Vec3d destination = i + 1 < chain.size() ? chain.get(i + 1).position : end;
                Coin coin = chain.get(i);
                Vec3d travel = destination.subtract(coin.position).normalize();
                coin.velocity = travel.multiply(1.15).add(0, 0.08, 0);
                coin.landed = false;
                coin.age = 0;
            }
            beamPoints.add(end);
            if (count >= 6) breakLine(p, world, last, end, count >= 9 ? 1 : 0);
        }

        PacketByteBuf fx = packet(8);
        fx.writeFloat(beamSize);
        fx.writeInt(beamPoints.size());
        for (Vec3d point : beamPoints) write(fx, point);
        send(world, p.getPos(), fx, 128);
        pose(p, 1, 7);
        p.swingHand(Hand.MAIN_HAND, true);
        world.spawnParticles(net.minecraft.particle.ParticleTypes.FLAME,
                muzzle.x, muzzle.y, muzzle.z, 8, 0.08, 0.08, 0.08, 0.02);
        sound(p, SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, 1.1f);
    }

    private static Entity rayTarget(ServerPlayerEntity p, Vec3d from, Vec3d to) {
        ServerWorld world = (ServerWorld) p.world;
        Entity best = null;
        double bestDistance = from.squaredDistanceTo(to);
        for (Entity entity : world.getOtherEntities(p, new Box(from, to).expand(0.8), Game::isMobTarget)) {
            Optional<Vec3d> hit = entity.getBoundingBox().expand(0.18).raycast(from, to);
            if (hit.isPresent()) {
                double distance = from.squaredDistanceTo(hit.get());
                if (distance < bestDistance) { bestDistance = distance; best = entity; }
            }
        }
        return best;
    }

    private static Entity nearestLiving(ServerPlayerEntity p, Vec3d from, double radius) {
        Entity best = null;
        double bestDistance = radius * radius;
        for (Entity entity : p.world.getOtherEntities(p,
                new Box(from, from).expand(radius), Game::isMobTarget)) {
            double distance = entity.squaredDistanceTo(from);
            if (distance < bestDistance) { bestDistance = distance; best = entity; }
        }
        return best;
    }

    private static void breakLine(ServerPlayerEntity p, ServerWorld world, Vec3d from, Vec3d to, int radius) {
        Vec3d delta = to.subtract(from);
        double length = delta.length();
        if (length < 0.1) return;
        Vec3d direction = delta.normalize();
        int removed = 0;
        for (double distance = 0; distance < length && removed < 45; distance += 0.8) {
            BlockPos center = new BlockPos(from.add(direction.multiply(distance)));
            for (int x = -radius; x <= radius && removed < 45; x++)
                for (int y = -radius; y <= radius && removed < 45; y++)
                    for (int z = -radius; z <= radius && removed < 45; z++)
                        if (erase(p, world, center.add(x, y, z))) removed++;
        }
    }

    private static boolean erase(ServerPlayerEntity p, ServerWorld world, BlockPos pos) {
        BlockState block = world.getBlockState(pos);
        if (block.isAir() || block.getHardness(world, pos) < 0 || block.hasBlockEntity()
                || !p.getAbilities().allowModifyWorld || !world.canPlayerModifyAt(p, pos)) return false;
        return world.setBlockState(pos, Blocks.AIR.getDefaultState(), 18);
    }

    private static void damage(ServerPlayerEntity p, State s, Entity target, float amount) {
        if (target == p || !target.isAlive()) return;
        target.timeUntilRegen = 0;
        target.damage(DamageSource.player(p), amount * s.damageScale);
    }

    private static boolean isLiving(Entity entity) {
        return entity instanceof LivingEntity && entity.isAlive();
    }

    /** Gun fire and coin ricochets are PvE-only: never acquire another player. */
    private static boolean isMobTarget(Entity entity) {
        return entity instanceof LivingEntity && !(entity instanceof PlayerEntity) && entity.isAlive();
    }

    private static void syncFlags(ServerPlayerEntity p, State s) {
        int flags = (s.shadowMode ? 1 : 0) | (s.shadowRun ? 2 : 0)
                | (s.windupTicks > 0 ? 4 : 0) | (s.recoveryTicks > 0 ? 8 : 0);
        PacketByteBuf buf = packet(0);
        buf.writeInt(p.getId());
        buf.writeInt(flags);
        send((ServerWorld) p.world, p.getPos(), buf, 128);
    }

    private static void syncHud(ServerPlayerEntity p, State s) {
        if (p.age % 4 != 0) return;
        PacketByteBuf buf = packet(1);
        for (int i = 0; i < 3; i++) buf.writeInt(s.cooldowns[i]);
        buf.writeInt(s.coinCharges);
        ServerPlayNetworking.send(p, DarkKatana.FX, buf);
    }

    private static void sendLunge(ServerWorld world, Vec3d from, Vec3d direction) {
        PacketByteBuf buf = packet(2);
        write(buf, from);
        write(buf, direction);
        send(world, from, buf, 96);
    }

    private static void pose(ServerPlayerEntity p, int type, int duration) {
        PacketByteBuf buf = packet(10);
        buf.writeInt(p.getId());
        buf.writeInt(type);
        buf.writeInt(duration);
        send((ServerWorld) p.world, p.getPos(), buf, 96);
    }

    private static void message(ServerPlayerEntity p, String value) {
        p.sendMessage(new LiteralText(value), true);
    }

    private static void sound(ServerPlayerEntity p, SoundEvent event, float pitch) {
        p.world.playSound(null, p.getX(), p.getY(), p.getZ(), event,
                SoundCategory.PLAYERS, 1f, pitch);
    }

    private static PacketByteBuf packet(int type) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeInt(type);
        return buf;
    }

    private static void write(PacketByteBuf buf, Vec3d vector) {
        buf.writeDouble(vector.x);
        buf.writeDouble(vector.y);
        buf.writeDouble(vector.z);
    }

    private static void send(ServerWorld world, Vec3d position, PacketByteBuf buffer, double range) {
        for (ServerPlayerEntity viewer : PlayerLookup.around(world, position, range)) {
            ServerPlayNetworking.send(viewer, DarkKatana.FX, PacketByteBufs.copy(buffer));
        }
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
