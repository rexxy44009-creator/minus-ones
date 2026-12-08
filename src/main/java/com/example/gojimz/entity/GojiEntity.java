package com.example.gojimz.entity;

import com.example.gojimz.GojiStats;
import com.example.gojimz.GojiStats.AttackSpec;
import com.example.gojimz.entity.ai.GojiChaseGoal;
import com.example.gojimz.entity.ai.GojiMoveControl;
import com.example.gojimz.entity.ai.GojiWanderGoal;
import com.example.gojimz.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Stage 2: full Bedrock state machine (spawn, idle, attacks, roars, corpse and resurrection),
 * custom health pool with regeneration, boss bar, terrain destruction for stomp / claw / bite / tail.
 * Stage 3 adds the heat ray (atomic breath + nuke), stage 4 the items, larp mode and world events.
 */
public class GojiEntity extends Monster implements GeoEntity {
    private static final EntityDataAccessor<Integer> DATA_STATE =
            SynchedEntityData.defineId(GojiEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_SWIM =
            SynchedEntityData.defineId(GojiEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_BRUN =
            SynchedEntityData.defineId(GojiEntity.class, EntityDataSerializers.BOOLEAN);

    private static final String ANIM = "animation.gojidraw_g_minus_zero.";
    private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop(ANIM + "idle");
    private static final RawAnimation WALK_ANIM = RawAnimation.begin().thenLoop(ANIM + "walk");
    private static final RawAnimation SWIM_ANIM = RawAnimation.begin().thenLoop(ANIM + "swimming");
    private static final RawAnimation DEATH_ANIM = RawAnimation.begin().thenPlay(ANIM + "death");
    private static final RawAnimation REGEN_ANIM = RawAnimation.begin().then(ANIM + "regeneration", Animation.LoopType.PLAY_ONCE);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private final ServerBossEvent bossEvent = new ServerBossEvent(
            Component.literal("Godzilla (-0.0)"), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);

    // server-side state
    private float pool = GojiStats.MAX_HEALTH;
    private int stateTicks;
    private int attackDelay;
    private int heatRayCooldown;
    private boolean regenerating;
    private int regenTicks;
    private float regenTarget;
    private float regenPerStep;
    private int stepCounter;
    private final ArrayDeque<int[]> columns = new ArrayDeque<>();   // {x, y0, y1, z} still to clear
    private List<List<int[]>> tailBuckets;
    private int tailBaseX;
    private int tailBaseY;
    private int tailBaseZ;
    private int tailSweepTick = -1;

    public GojiEntity(EntityType<? extends GojiEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
        this.setMaxUpStep(10.0F);
        this.xpReward = 0;
        this.moveControl = new GojiMoveControl(this);
        this.bossEvent.setDarkenScreen(false);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                // Real health lives in the "pool" field (vanilla caps max health at 1024).
                .add(Attributes.MAX_HEALTH, 1024.0D)
                .add(Attributes.MOVEMENT_SPEED, GojiStats.MOVE_SPEED)
                .add(Attributes.FOLLOW_RANGE, 200.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
    }

    // ------------------------------------------------------------------------------------------
    // data / dimensions
    // ------------------------------------------------------------------------------------------

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_STATE, GojiState.SPAWNING.ordinal());
        this.entityData.define(DATA_SWIM, false);
        this.entityData.define(DATA_BRUN, false);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        if (DATA_STATE.equals(key) || DATA_SWIM.equals(key)) {
            this.refreshDimensions();
        }
        super.onSyncedDataUpdated(key);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        if (getState().corpse) {
            return EntityDimensions.scalable(GojiStats.CORPSE_WIDTH, GojiStats.CORPSE_HEIGHT);
        }
        if (this.entityData.get(DATA_SWIM)) {
            return EntityDimensions.scalable(GojiStats.WATER_WIDTH, GojiStats.WATER_HEIGHT);
        }
        return EntityDimensions.scalable(GojiStats.LAND_WIDTH, GojiStats.LAND_HEIGHT);
    }

    public GojiState getState() {
        return GojiState.byId(this.entityData.get(DATA_STATE));
    }

    private void setState(GojiState state) {
        this.entityData.set(DATA_STATE, state.ordinal());
        this.stateTicks = 0;
        this.stepCounter = 0;
    }

    /** True while the dorsal plates are cooling after a heat ray (selects the "brun" texture). */
    public boolean isBrun() {
        return this.entityData.get(DATA_BRUN);
    }

    private void setBrun(boolean brun) {
        this.entityData.set(DATA_BRUN, brun);
    }

    public boolean isSwimMode() {
        return this.entityData.get(DATA_SWIM);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("GojiPool", this.pool);
        tag.putInt("GojiState", getState().ordinal());
        tag.putInt("GojiStateTicks", this.stateTicks);
        tag.putInt("GojiHeatCooldown", this.heatRayCooldown);
        tag.putBoolean("GojiBrun", isBrun());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("GojiPool")) {
            this.pool = tag.getFloat("GojiPool");
        }
        if (tag.contains("GojiState")) {
            this.entityData.set(DATA_STATE, tag.getInt("GojiState"));
            this.stateTicks = tag.getInt("GojiStateTicks");
        }
        this.heatRayCooldown = tag.getInt("GojiHeatCooldown");
        setBrun(tag.getBoolean("GojiBrun"));
        if (this.hasCustomName()) {
            this.bossEvent.setName(this.getDisplayName());
        }
    }

    @Override
    public void setCustomName(Component name) {
        super.setCustomName(name);
        this.bossEvent.setName(this.getDisplayName());
    }

    // ------------------------------------------------------------------------------------------
    // goals
    // ------------------------------------------------------------------------------------------

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new GojiChaseGoal(this));
        this.goalSelector.addGoal(7, new GojiWanderGoal(this));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, GojiEntity.class));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
                GojiEntity::isValidTarget));
    }

    private static boolean isValidTarget(LivingEntity e) {
        if (e instanceof GojiEntity || e instanceof ArmorStand) {
            return false;
        }
        if (e instanceof Animal || e instanceof WaterAnimal || e instanceof AmbientCreature || e instanceof Allay) {
            return false;
        }
        return !e.getTags().contains("godzilla_non_hostile") && !e.getTags().contains("dummy");
    }

    private static boolean canHarm(LivingEntity e) {
        return e.isAlive() && !(e instanceof GojiEntity) && !e.getTags().contains("dummy");
    }

    @Override
    public boolean removeWhenFarAway(double distanceSqr) {
        return false;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected boolean isImmobile() {
        return super.isImmobile() || getState().corpse;
    }

    // ------------------------------------------------------------------------------------------
    // damage, health pool, regeneration, corpse
    // ------------------------------------------------------------------------------------------

    private static boolean ignoresDamage(DamageSource source) {
        return source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.IS_DROWNING)
                || source.is(DamageTypeTags.IS_LIGHTNING)
                || source.is(DamageTypeTags.IS_FREEZING)
                || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.FALLING_ANVIL)
                || source.is(DamageTypes.FALLING_BLOCK)
                || source.is(DamageTypes.WITHER)
                || source.is(DamageTypes.THORNS)
                || source.is(DamageTypes.FIREWORKS);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level().isClientSide) {
            return false;
        }
        // /kill and the void really kill him
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }
        if (ignoresDamage(source) || source.getEntity() instanceof GojiEntity) {
            return false;
        }
        if (getState().corpse || this.regenerating) {
            return false;
        }
        float dealt = Math.min(amount, GojiStats.MAX_HIT);
        if (dealt <= 0.0F) {
            return false;
        }
        this.pool = Math.max(0.0F, this.pool - dealt);
        if (source.getEntity() instanceof LivingEntity attacker) {
            this.setLastHurtByMob(attacker);
        }
        if (this.invulnerableTime <= 10) {
            this.invulnerableTime = 20;
            this.level().broadcastEntityEvent(this, (byte) 2);
        }

        boolean bigHit = dealt >= GojiStats.BIG_HIT;
        boolean low = this.pool <= GojiStats.LOW_HEALTH;
        if (!bigHit && !low) {
            return true;
        }
        if (low && this.random.nextFloat() < GojiStats.DEATH_CHANCE) {
            startCorpse();
            return true;
        }
        boolean partial = this.random.nextFloat() < GojiStats.PARTIAL_CHANCE;
        float ratio = partial
                ? GojiStats.PARTIAL_MIN + this.random.nextFloat() * (GojiStats.PARTIAL_MAX - GojiStats.PARTIAL_MIN)
                : 1.0F;
        startRegen(Math.max(GojiStats.MAX_HEALTH * ratio, this.pool));
        return true;
    }

    private void startRegen(float target) {
        this.regenerating = true;
        this.regenTicks = 0;
        this.regenTarget = target;
        int steps = Mth.ceil(GojiStats.REGEN_TICKS / (float) GojiStats.REGEN_STEP_TICKS);
        this.regenPerStep = (target - this.pool) / steps;
        this.triggerAnim("overlay", "regen");
    }

    private void tickRegen() {
        if (!this.regenerating) {
            return;
        }
        this.regenTicks++;
        if (this.regenTicks % GojiStats.REGEN_STEP_TICKS == 0) {
            this.pool = Math.min(this.regenTarget, this.pool + this.regenPerStep);
        }
        if (this.regenTicks >= GojiStats.REGEN_TICKS) {
            this.pool = Math.max(this.pool, this.regenTarget);
            this.regenerating = false;
        }
    }

    /** "Death": he drops, then slowly heals for 50 s and gets up again unless the body is burned. */
    private void startCorpse() {
        this.regenerating = false;
        this.pool = 1.0F;
        this.setTarget(null);
        this.setBrun(false);
        this.heatRayCooldown = 0;
        this.setState(GojiState.DEAD1);
    }

    private void tickCorpse(GojiState s) {
        if (s == GojiState.DEAD1) {
            this.pool = 1.0F;
        } else if (s == GojiState.DEAD2) {
            float k = Mth.clamp(this.stateTicks / (float) GojiState.DEAD2.duration, 0.0F, 1.0F);
            this.pool = 1.0F + (GojiStats.MAX_HEALTH - 1.0F) * k;
        } else if (s == GojiState.DEAD3) {
            this.pool = GojiStats.MAX_HEALTH;
        }
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (getState() == GojiState.DEAD2) {
            ItemStack stack = player.getItemInHand(hand);
            if (!this.level().isClientSide) {
                if (stack.is(Items.FLINT_AND_STEEL)) {
                    stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                    burnCorpse();
                } else {
                    this.setState(GojiState.DEAD3);   // "Wake up Gojira!!!!!"
                }
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        return super.mobInteract(player, hand);
    }

    private void burnCorpse() {
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.FLINTANDSTEEL_USE, SoundSource.HOSTILE, 8.0F, 1.0F);
        // TODO stage 4: drop the loot (godzilla_flash and dorsal_plate_specimen) once those items exist.
        this.discard();
    }

    // real death (/kill, void): play the death animation, then disappear
    @Override
    protected void tickDeath() {
        this.deathTime++;
        if (this.deathTime >= 140 && !this.level().isClientSide() && !this.isRemoved()) {
            this.level().broadcastEntityEvent(this, (byte) 60);
            this.remove(Entity.RemovalReason.KILLED);
        }
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        super.remove(reason);
        this.bossEvent.removeAllPlayers();
    }

    // ------------------------------------------------------------------------------------------
    // server tick: state machine
    // ------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide && this.isAlive()) {
            serverTick();
        }
    }

    private void serverTick() {
        GojiState s = getState();
        this.stateTicks++;

        if (s == GojiState.SPAWNING && this.stateTicks == 1) {
            broadcastSound(ModSounds.get("entity.gojidraw_minus_zero.spawn_theme"), 500.0D);
        }
        if (this.heatRayCooldown > 0 && --this.heatRayCooldown == 0) {
            setBrun(false);
        }
        if (this.attackDelay > 0) {
            this.attackDelay--;
        }
        tickRegen();
        tickCorpse(s);
        tickTerrain();
        if (this.tickCount % 10 == 0) {
            updateSwimMode();
            updateBossBar();
        }

        switch (s) {
            case IDLE -> tickIdle();
            case ATTACK1 -> tickStrike(22, 2.0D, 13.0D, 15.0D, GojiStats.CLAW, true);
            case ATTACK2 -> tickStrike(22, -2.0D, 13.0D, 15.0D, GojiStats.CLAW, true);
            case BITE -> tickStrike(10, 0.0D, 13.0D, 15.0D, GojiStats.BITE, true);
            case STOMP -> tickStrike(32, -7.0D, 0.0D, 10.0D, GojiStats.STOMP, true);
            case STOMP2 -> tickStrike(32, 7.0D, 0.0D, 10.0D, GojiStats.STOMP, true);
            case TAIL -> tickTail();
            default -> { }
        }
        tickSteps(s);

        GojiState now = getState();
        if (now == s && s.duration > 0 && this.stateTicks >= s.duration) {
            finishState(s);
        }
    }

    private void finishState(GojiState s) {
        switch (s) {
            case HEAT_RAY -> {
                setState(GojiState.BREATHING);
                enterBrun();
            }
            case BREATHING -> enterRoar();
            case DEAD1 -> setState(GojiState.DEAD2);
            case DEAD2 -> setState(GojiState.DEAD3);
            case DEAD3 -> {
                this.pool = GojiStats.MAX_HEALTH;
                enterRoar();
            }
            default -> {
                setState(GojiState.IDLE);
                this.attackDelay = 10;
            }
        }
    }

    private void enterBrun() {
        setBrun(true);
        this.heatRayCooldown = GojiStats.HEAT_RAY_COOLDOWN_TICKS;
    }

    private void enterRoar() {
        int r = this.random.nextInt(100);
        setState(r < 33 ? GojiState.ROAR : r < 66 ? GojiState.ROAR2 : GojiState.ROAR3);
        enterBrun();
    }

    private void tickIdle() {
        LivingEntity target = getTarget();
        if (target == null || !target.isAlive()) {
            return;
        }
        faceTarget();
        if (this.attackDelay > 0) {
            return;
        }
        double dx = target.getX() - this.getX();
        double dz = target.getZ() - this.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal <= GojiStats.ATTACK_TRIGGER_RANGE) {
            chooseAttack();
        } else if (GojiStats.HEAT_RAY_ENABLED && horizontal > 10.0D && this.heatRayCooldown <= 0
                && this.tickCount % 40 == 0 && this.random.nextFloat() < GojiStats.HEAT_RAY_CHANCE) {
            setState(GojiState.HEAT_RAY);
        }
    }

    /** Weights from gojidraw_kaiju:random: stomp 15, stomp2 15, tail 10, claw 20, claw2 20, bite 20. */
    private void chooseAttack() {
        int r = this.random.nextInt(100);
        GojiState next;
        if (r < 15) {
            next = GojiState.STOMP;
        } else if (r < 30) {
            next = GojiState.STOMP2;
        } else if (r < 40) {
            next = GojiState.TAIL;
        } else if (r < 60) {
            next = GojiState.ATTACK1;
        } else if (r < 80) {
            next = GojiState.ATTACK2;
        } else {
            next = GojiState.BITE;
        }
        setState(next);
    }

    private void tickStrike(int frame, double left, double up, double forward, AttackSpec spec, boolean crater) {
        if (this.stateTicks < frame) {
            faceTarget();
        } else if (this.stateTicks == frame) {
            Vec3 center = offset(left, up, forward);
            dealDamage(center, spec.damageRadius(), spec.damage());
            knockback(center, spec.knockbackRadius(), spec.knockbackForce(), spec.knockbackUp());
            if (crater) {
                startCrater(center.x, Mth.floor(this.getY()), center.z);
            }
        }
    }

    private void tickTail() {
        if (this.stateTicks < 45) {
            faceTarget();
        }
        if (this.stateTicks == 45) {
            startTailSweep();
        }
        if (this.stateTicks == 63) {
            Vec3 center = offset(0.0D, 13.0D, 0.0D);
            dealDamage(center, GojiStats.TAIL.damageRadius(), GojiStats.TAIL.damage());
            knockback(center, GojiStats.TAIL.knockbackRadius(), GojiStats.TAIL.knockbackForce(), GojiStats.TAIL.knockbackUp());
        }
    }

    /** Every 2.5 s of walking each foot lands: small damage around him. */
    private void tickSteps(GojiState s) {
        boolean walking = s.canMove && this.onGround() && !isSwimMode()
                && this.getDeltaMovement().horizontalDistanceSqr() > 1.0E-4D;
        if (!walking) {
            this.stepCounter = 0;
            return;
        }
        if (++this.stepCounter >= GojiStats.STEP_INTERVAL_TICKS) {
            this.stepCounter = 0;
            dealDamage(this.position(), GojiStats.STEP_RADIUS, GojiStats.STEP_DAMAGE);
        }
    }

    private void faceTarget() {
        LivingEntity target = getTarget();
        if (target == null) {
            return;
        }
        double dx = target.getX() - this.getX();
        double dz = target.getZ() - this.getZ();
        if (dx * dx + dz * dz < 4.0D) {
            return;
        }
        float wanted = (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        float y = Mth.approachDegrees(this.getYRot(), wanted, GojiStats.MAX_TURN_DEGREES);
        this.setYRot(y);
        this.setYHeadRot(y);
        this.yBodyRot = y;
    }

    // ------------------------------------------------------------------------------------------
    // attack helpers
    // ------------------------------------------------------------------------------------------

    /** Bedrock "^left ^up ^forward" relative to where he is facing. */
    private Vec3 offset(double left, double up, double forward) {
        double yaw = Math.toRadians(this.getYRot());
        double fx = -Math.sin(yaw);
        double fz = Math.cos(yaw);
        double lx = Math.cos(yaw);
        double lz = Math.sin(yaw);
        return new Vec3(this.getX() + lx * left + fx * forward, this.getY() + up, this.getZ() + lz * left + fz * forward);
    }

    private void dealDamage(Vec3 center, double radius, float damage) {
        DamageSource source = this.damageSources().mobAttack(this);
        AABB box = new AABB(center, center).inflate(radius);
        for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, box, GojiEntity::canHarm)) {
            if (e.distanceToSqr(center) <= radius * radius) {
                e.hurt(source, damage);
            }
        }
    }

    private void knockback(Vec3 center, double radius, double force, double up) {
        AABB box = new AABB(center, center).inflate(radius);
        for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, box, GojiEntity::canHarm)) {
            if (e.distanceToSqr(center) > radius * radius || e.getTags().contains("nonmovable")) {
                continue;
            }
            double dx = e.getX() - center.x;
            double dz = e.getZ() - center.z;
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 1.0E-4D) {
                dx = 0.0D;
                dz = 1.0D;
                len = 1.0D;
            }
            double push = Math.min(force, 4.0D);
            e.setDeltaMovement(dx / len * push, up, dz / len * push);
            e.hurtMarked = true;
        }
    }

    // ------------------------------------------------------------------------------------------
    // terrain destruction (goji_stomp_tail.js)
    // ------------------------------------------------------------------------------------------

    private boolean canGrief() {
        return GojiStats.TERRAIN_DAMAGE
                && this.level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
    }

    private void startCrater(double cx, int cy, double cz) {
        if (!canGrief()) {
            return;
        }
        int bx = Mth.floor(cx);
        int bz = Mth.floor(cz);
        int radius = (int) Math.floor(Math.sqrt(GojiStats.CRATER_RADIUS_SQ));
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int rest = GojiStats.CRATER_RADIUS_SQ - dx * dx - dz * dz;
                if (rest < 0) {
                    continue;
                }
                int h = Math.min(GojiStats.CRATER_HALF_HEIGHT, (int) Math.floor(Math.sqrt(rest)));
                this.columns.add(new int[] {bx + dx, cy - h, cy + h, bz + dz});
            }
        }
    }

    private void startTailSweep() {
        if (!canGrief()) {
            return;
        }
        this.tailBaseX = Mth.floor(this.getX());
        this.tailBaseY = Mth.floor(this.getY() + 0.1D);
        this.tailBaseZ = Mth.floor(this.getZ());
        int sweep = GojiStats.TAIL_SWEEP_TICKS;
        double yaw = Math.toRadians(this.getYRot());
        double start = Math.atan2(Math.cos(yaw), -Math.sin(yaw)) + Math.PI;
        this.tailBuckets = new ArrayList<>();
        for (int i = 0; i < sweep; i++) {
            this.tailBuckets.add(new ArrayList<>());
        }
        int r = GojiStats.TAIL_RADIUS;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) {
                    continue;
                }
                double rel = (Math.atan2(dz, dx) - start) % (2.0D * Math.PI);
                if (rel < 0.0D) {
                    rel += 2.0D * Math.PI;
                }
                int bucket = Math.min(sweep - 1, (int) Math.floor(rel / (2.0D * Math.PI) * sweep));
                this.tailBuckets.get(bucket).add(new int[] {dx, dz});
            }
        }
        this.tailSweepTick = 0;
    }

    private void tickTerrain() {
        if (this.tailSweepTick >= 0 && this.tailBuckets != null) {
            if (this.tailSweepTick < this.tailBuckets.size()) {
                for (int[] c : this.tailBuckets.get(this.tailSweepTick)) {
                    this.columns.add(new int[] {this.tailBaseX + c[0], this.tailBaseY, this.tailBaseY + GojiStats.TAIL_UP,
                            this.tailBaseZ + c[1]});
                }
                this.tailSweepTick++;
            } else {
                this.tailSweepTick = -1;
                this.tailBuckets = null;
            }
        }
        int n = 0;
        while (n < GojiStats.COLUMNS_PER_TICK && !this.columns.isEmpty()) {
            int[] c = this.columns.poll();
            clearColumn(c[0], c[1], c[2], c[3]);
            n++;
        }
    }

    private void clearColumn(int x, int y0, int y1, int z) {
        Level level = this.level();
        int lo = Math.max(level.getMinBuildHeight(), y0);
        int hi = Math.min(level.getMaxBuildHeight() - 1, y1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = lo; y <= hi; y++) {
            pos.set(x, y, z);
            if (!level.hasChunkAt(pos)) {
                return;
            }
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.is(Blocks.BEDROCK) || state.is(Blocks.WATER) || state.getDestroySpeed(level, pos) < 0.0F) {
                continue;
            }
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ------------------------------------------------------------------------------------------
    // misc server helpers
    // ------------------------------------------------------------------------------------------

    private void updateSwimMode() {
        boolean wantSwim = !getState().corpse
                && this.level().getFluidState(this.blockPosition().above(2)).is(FluidTags.WATER);
        if (wantSwim != isSwimMode()) {
            this.entityData.set(DATA_SWIM, wantSwim);
        }
    }

    private void updateBossBar() {
        this.bossEvent.setProgress(Mth.clamp(this.pool / GojiStats.MAX_HEALTH, 0.0F, 1.0F));
        if (this.level() instanceof ServerLevel serverLevel) {
            for (ServerPlayer player : serverLevel.players()) {
                if (player.distanceToSqr(this) <= 64.0D * 64.0D) {
                    this.bossEvent.addPlayer(player);
                } else {
                    this.bossEvent.removePlayer(player);
                }
            }
        }
    }

    private void broadcastSound(SoundEvent sound, double radius) {
        if (sound == null || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        ClientboundSoundPacket packet = new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
                SoundSource.HOSTILE, this.getX(), this.getY(), this.getZ(), 1.0F, 1.0F, this.random.nextLong());
        for (ServerPlayer player : serverLevel.players()) {
            if (player.distanceToSqr(this) <= radius * radius) {
                player.connection.send(packet);
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // sounds
    // ------------------------------------------------------------------------------------------

    @Override
    protected SoundEvent getAmbientSound() {
        return getState().corpse ? null : ModSounds.get("entity.gojidraw_minus_zero.ambient");
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.get("entity.gojidraw_minus_zero.hurt");
    }

    @Override
    protected SoundEvent getDeathSound() {
        return ModSounds.get("entity.gojidraw_minus_zero.pass_out");
    }

    @Override
    public float getVoicePitch() {
        return 0.6F + this.random.nextFloat() * 0.3F;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        // footsteps come from the "step" sound keyframes in the walk animation
    }

    // ------------------------------------------------------------------------------------------
    // GeckoLib
    // ------------------------------------------------------------------------------------------

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        AnimationController<GojiEntity> main = new AnimationController<>(this, "main", 5, this::mainPredicate);
        main.setSoundKeyframeHandler(event -> playKeyframeSound(event.getKeyframeData().getSound()));
        main.setParticleKeyframeHandler(event -> { });   // particles come in stage 3
        controllers.add(main);

        AnimationController<GojiEntity> overlay = new AnimationController<>(this, "overlay", 0, state -> PlayState.STOP);
        overlay.triggerableAnim("regen", REGEN_ANIM);
        overlay.setSoundKeyframeHandler(event -> playKeyframeSound(event.getKeyframeData().getSound()));
        overlay.setParticleKeyframeHandler(event -> { });
        controllers.add(overlay);
    }

    private void playKeyframeSound(String key) {
        SoundEvent sound = ModSounds.byAnimKey(key);
        if (sound != null && this.level().isClientSide) {
            this.level().playLocalSound(this.getX(), this.getY(), this.getZ(), sound, SoundSource.HOSTILE, 1.0F, 1.0F, false);
        }
    }

    private PlayState mainPredicate(AnimationState<GojiEntity> state) {
        if (this.isDeadOrDying()) {
            return state.setAndContinue(DEATH_ANIM);
        }
        GojiState s = getState();
        if (s.animation != null) {
            return state.setAndContinue(s.animation);
        }
        if (isSwimMode()) {
            return state.setAndContinue(SWIM_ANIM);
        }
        return state.setAndContinue(state.isMoving() ? WALK_ANIM : IDLE_ANIM);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
