package dev.katanaofdarkness.combat;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CombatController {
    private static final Map<UUID, CombatState> STATES = new ConcurrentHashMap<>();
    private CombatController() {}
    public static CombatState state(PlayerEntity p) { return STATES.computeIfAbsent(p.getUuid(), id -> new CombatState()); }
    public static void toggleWeaponMode(PlayerEntity p) { CombatState s=state(p); s.katanaMode=!s.katanaMode; sync(p,s); }
    public static void handle(ServerPlayerEntity p,int action,int arg) {
        CombatState s=state(p);
        switch(action) {
            case 0 -> { if(!s.katanaMode||s.shadowCooldown>0||s.shadowRun)return; s.shadowRun=true;s.shadowTicks=200;s.shadowCooldown=500;p.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED,205,2));p.addStatusEffect(new StatusEffectInstance(StatusEffects.JUMP_BOOST,205,1));burst((ServerWorld)p.getWorld(),p.getPos(),24,.8); }
            case 1 -> dash(p,s);
            case 2 -> coin(p,s);
            case 3 -> fireCoins(p,s);
            case 4 -> siphon(p,s);
            case 5 -> { if(s.katanaMode)melee(p,s);else fireCoins(p,s); }
            case 6 -> { if(s.katanaMode)startUltimate(p,s); }
            default -> { }
        }
        sync(p,s);
    }
    public static void tick(MinecraftServer server) {
        for(ServerPlayerEntity p:server.getPlayerManager().getPlayerList()) {
            CombatState s=state(p);s.tickCooldowns();
            if(s.shadowRun) { if(--s.shadowTicks<=0){s.shadowRun=false;p.removeStatusEffect(StatusEffects.SPEED);p.removeStatusEffect(StatusEffects.JUMP_BOOST);} else {shadowPulse(p);Vec3d v=p.getRotationVector();Vec3d h=new Vec3d(v.x,0,v.z).normalize();if(h.lengthSquared()>.001)p.addVelocity(h.multiply(.018));p.velocityModified=true;} }
            if(s.ultimateActive)tickUltimate(p,s);
            if(s.ultimateCharge>0 && ++s.ultimateCharge>=70){s.ultimateCharge=0;startUltimate(p,s);}
        }
    }
    private static void dash(ServerPlayerEntity p,CombatState s) {
        if(s.dashCooldown>0||!s.katanaMode)return;s.dashCooldown=36;Vec3d d=p.getRotationVector().normalize();p.setVelocity(d.multiply(1.45).add(0,.08,0));p.velocityModified=true;Vec3d c=p.getPos().add(d.multiply(2.4));
        for(LivingEntity e:p.getWorld().getEntitiesByClass(LivingEntity.class,new Box(c,c).expand(1.65),e->e!=p&&e.isAlive())){e.damage(DamageSource.player(p),7);e.takeKnockback(.75,-d.x,-d.z);}burst((ServerWorld)p.getWorld(),c,22,.7);p.getWorld().playSound(null,p.getBlockPos(),SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,SoundCategory.PLAYERS,.9f,.65f);
    }
    private static void coin(ServerPlayerEntity p,CombatState s) { if(s.coinCooldown>0||s.coinsInFlight>=9)return;s.coinCooldown=3;s.coinsInFlight=Math.min(9,s.coinsInFlight+1);Vec3d v=p.getEyePos().add(p.getRotationVector().multiply(.8));((ServerWorld)p.getWorld()).spawnParticles(ParticleTypes.CRIT,v.x,v.y,v.z,7,.12,.12,.12,.04); }
    private static void fireCoins(ServerPlayerEntity p,CombatState s) { if(s.pistolCooldown>0)return;int n=s.coinsInFlight;if(n==0){pistol(p,s);return;}s.coinsInFlight=0;s.pistolCooldown=40;float mult=n>=9?50:n>=6?10:n>=3?3:1;Vec3d a=p.getEyePos(),d=p.getRotationVector().normalize(),b=a.add(d.multiply(48));
        for(LivingEntity e:p.getWorld().getEntitiesByClass(LivingEntity.class,new Box(a,b).expand(1),e->e!=p&&e.isAlive())){Vec3d t=e.getPos().subtract(a);if(t.lengthSquared()<2304&&t.normalize().dotProduct(d)>.975){e.damage(DamageSource.player(p),4*mult);e.takeKnockback(n>=9?2.8:.65,-d.x,-d.z);}}
        ((ServerWorld)p.getWorld()).spawnParticles(ParticleTypes.SOUL_FIRE_FLAME,a.x,a.y,a.z,28,.2,.2,.2,.04);p.getWorld().playSound(null,p.getBlockPos(),SoundEvents.ENTITY_GHAST_SHOOT,SoundCategory.PLAYERS,.9f,n>=9?.55f:1.1f);
    }
    private static void pistol(ServerPlayerEntity p,CombatState s) { if(s.pistolCooldown>0)return;s.pistolCooldown=40;Vec3d a=p.getEyePos(),d=p.getRotationVector().normalize(),b=a.add(d.multiply(48));for(LivingEntity e:p.getWorld().getEntitiesByClass(LivingEntity.class,new Box(a,b).expand(.55),e->e!=p&&e.isAlive())){Vec3d t=e.getPos().subtract(a);if(t.lengthSquared()<2304&&t.normalize().dotProduct(d)>.992){e.damage(DamageSource.player(p),6);break;}}((ServerWorld)p.getWorld()).spawnParticles(ParticleTypes.CRIT,a.x,a.y,a.z,12,.08,.08,.08,.2);p.getWorld().playSound(null,p.getBlockPos(),SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST,SoundCategory.PLAYERS,.6f,1.2f); }
    private static void siphon(ServerPlayerEntity p,CombatState s) { if(s.siphonCooldown>0)return;s.siphonCooldown=300;ServerWorld w=(ServerWorld)p.getWorld();int hits=0;for(LivingEntity e:w.getEntitiesByClass(LivingEntity.class,p.getBoundingBox().expand(30),e->e!=p&&e.isAlive())){e.damage(DamageSource.WITHER,2);e.addStatusEffect(new StatusEffectInstance(StatusEffects.WITHER,45,0));hits++;}if(hits>0)p.heal(Math.min(hits,12));burst(w,p.getPos(),42,1.1);w.playSound(null,p.getBlockPos(),SoundEvents.ENTITY_WITHER_AMBIENT,SoundCategory.PLAYERS,.7f,.8f); }
    private static void melee(ServerPlayerEntity p,CombatState s) { if(s.slashCooldown>0)return;s.slashCooldown=9;s.comboStep=s.comboWindow>0?s.comboStep%3+1:1;s.comboWindow=28;Vec3d d=p.getRotationVector().normalize(),c=p.getEyePos().add(d.multiply(2));float damage=s.comboStep==3?11:7;for(LivingEntity e:p.getWorld().getEntitiesByClass(LivingEntity.class,new Box(c,c).expand(3),e->e!=p&&e.isAlive())){Vec3d o=e.getPos().subtract(p.getPos()).normalize();if(o.dotProduct(d)>.35){e.damage(DamageSource.player(p),damage);e.takeKnockback(.45,-d.x,-d.z);}}burst((ServerWorld)p.getWorld(),c,14+s.comboStep*5,.45);p.getWorld().playSound(null,p.getBlockPos(),SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP,SoundCategory.PLAYERS,1,.75f+s.comboStep*.12f); }
    private static void shadowPulse(ServerPlayerEntity p) { ServerWorld w=(ServerWorld)p.getWorld();for(LivingEntity e:w.getEntitiesByClass(LivingEntity.class,p.getBoundingBox().expand(4.5),e->e!=p&&e.isAlive()))if(p.age%10==0){e.damage(DamageSource.MAGIC,1);e.takeKnockback(.25,p.getX()-e.getX(),p.getZ()-e.getZ());}if(p.age%4==0){w.spawnParticles(ParticleTypes.SMOKE,p.getX(),p.getY()+.9,p.getZ(),5,.5,.6,.5,.015);w.spawnParticles(ParticleTypes.SOUL,p.getX(),p.getY()+.7,p.getZ(),3,.4,.5,.4,.01);} }
    private static void startUltimate(ServerPlayerEntity p,CombatState s) { if(s.ultimateCooldown>0||s.ultimateActive)return;s.ultimateCooldown=2400;s.ultimateActive=true;s.ultimateTicks=200;p.addStatusEffect(new StatusEffectInstance(StatusEffects.RESISTANCE,45,4));ServerWorld w=(ServerWorld)p.getWorld();w.playSound(null,p.getBlockPos(),SoundEvents.ENTITY_WITHER_SPAWN,SoundCategory.PLAYERS,1.5f,.55f);burst(w,p.getPos().add(0,2,0),100,2); }
    private static void tickUltimate(ServerPlayerEntity p,CombatState s) { ServerWorld w=(ServerWorld)p.getWorld();Vec3d o=p.getPos().add(0,10,0);if(s.ultimateTicks%4==0){w.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME,o.x,o.y,o.z,16,2,1,2,.04);w.spawnParticles(ParticleTypes.PORTAL,o.x,o.y,o.z,28,2.2,1.2,2.2,.12);}for(LivingEntity e:w.getEntitiesByClass(LivingEntity.class,new Box(p.getBlockPos()).expand(50),e->e!=p&&e.isAlive())){double dist=e.getPos().distanceTo(o);if(dist<50&&p.age%10==0){e.damage(DamageSource.MAGIC,(float)Math.max(2,14-dist*.2));Vec3d pull=o.subtract(e.getPos()).normalize();e.addVelocity(pull.multiply(.16));e.velocityModified=true;}}if(--s.ultimateTicks<=0){s.ultimateActive=false;for(int i=0;i<5;i++){Vec3d q=p.getPos().add((Math.random()-.5)*28,0,(Math.random()-.5)*28);w.spawnParticles(ParticleTypes.ELECTRIC_SPARK,q.x,q.y+3,q.z,32,.8,1.5,.8,.12);for(LivingEntity victim:w.getEntitiesByClass(LivingEntity.class,new Box(q,q).expand(5),e->e!=p&&e.isAlive())){victim.damage(DamageSource.MAGIC,18.0f);victim.addStatusEffect(new StatusEffectInstance(StatusEffects.SLOWNESS,50,1));}}burst(w,p.getPos(),160,2.8);} }
    private static void burst(ServerWorld w,Vec3d p,int n,double spread) { w.spawnParticles(ParticleTypes.SOUL,p.x,p.y+.8,p.z,n,spread,spread,spread,.035);w.spawnParticles(ParticleTypes.SMOKE,p.x,p.y+.8,p.z,n/2,spread,spread,spread,.025); }
    private static void sync(PlayerEntity p,CombatState s) { p.getMainHandStack().getOrCreateNbt().putBoolean("KatanaMode",s.katanaMode);p.getMainHandStack().getOrCreateNbt().putBoolean("ShadowRun",s.shadowRun);p.getMainHandStack().getOrCreateNbt().putInt("Coins",s.coinsInFlight); }
}
