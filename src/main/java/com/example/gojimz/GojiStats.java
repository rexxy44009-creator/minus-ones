package com.example.gojimz;

/**
 * Every tunable number from the Bedrock add-on in one place.
 * Values are copied from the original scripts / behaviour JSON.
 */
public final class GojiStats {
    private GojiStats() {}

    /** Damage, damage radius, knockback radius, knockback force, knockback upward push. */
    public record AttackSpec(float damage, double damageRadius, double knockbackRadius,
                             double knockbackForce, double knockbackUp) {}

    // ---- health & regeneration (minus_zero_regeneration.js) ----
    public static final float MAX_HEALTH = 521_788F;
    public static final float MAX_HIT = 30_500F;          // every hit is capped to this
    public static final float BIG_HIT = 13_750F;          // a hit this big triggers regeneration
    public static final float LOW_HEALTH = 221_788F;      // at or below this he is "low"
    public static final float DEATH_CHANCE = 1.0F;        // chance he "dies" when hit while low
    public static final float PARTIAL_CHANCE = 0.20F;     // chance regeneration only heals partly
    public static final float PARTIAL_MIN = 0.4F;
    public static final float PARTIAL_MAX = 0.5F;
    public static final int REGEN_TICKS = 60;
    public static final int REGEN_STEP_TICKS = 4;

    // ---- movement ----
    public static final double MOVE_SPEED = 0.33D;
    public static final float MAX_TURN_DEGREES = 3.0F;    // movement.basic max_turn
    public static final double CHASE_STOP_DISTANCE = 14.0D;
    public static final int WANDER_RADIUS = 35;

    // ---- hitbox (Bedrock collision is 5 wide, its custom hit test is 30 wide) ----
    public static final float LAND_WIDTH = 12.0F;         // set to 5.0F for the exact Bedrock collision
    public static final float LAND_HEIGHT = 36.0F;
    public static final float WATER_WIDTH = 5.5F;
    public static final float WATER_HEIGHT = 4.7F;
    public static final float CORPSE_WIDTH = 5.0F;
    public static final float CORPSE_HEIGHT = 16.0F;

    // ---- attacks (animation timeline + mcfunction damage) ----
    public static final int ATTACK_TRIGGER_RANGE = 20;    // target_nearby_sensor inside_range
    public static final AttackSpec CLAW = new AttackSpec(13_950F, 20, 30, 2.1, 0.5);
    public static final AttackSpec BITE = new AttackSpec(33_950F, 25, 30, 2.1, 0.5);
    public static final AttackSpec STOMP = new AttackSpec(100_500F, 28, 35, 2.1, 0.9);
    public static final AttackSpec TAIL = new AttackSpec(400_500F, 50, 75, 3.0, 0.5);
    public static final float STEP_DAMAGE = 5.0F;
    public static final double STEP_RADIUS = 15.0D;
    public static final int STEP_INTERVAL_TICKS = 50;

    // ---- terrain destruction (goji_stomp_tail.js) ----
    public static final boolean TERRAIN_DAMAGE = true;     // still respects the mobGriefing gamerule
    public static final int CRATER_RADIUS_SQ = 36;
    public static final int CRATER_HALF_HEIGHT = 3;
    public static final int TAIL_RADIUS = 45;
    public static final int TAIL_UP = 10;
    public static final int TAIL_SWEEP_TICKS = 30;
    public static final int COLUMNS_PER_TICK = 450;

    // ---- heat ray (stage 3) ----
    public static final boolean HEAT_RAY_ENABLED = false;
    public static final int HEAT_RAY_COOLDOWN_TICKS = 2000; // brun animation is 100 s long
    public static final float HEAT_RAY_CHANCE = 0.15F;
}
