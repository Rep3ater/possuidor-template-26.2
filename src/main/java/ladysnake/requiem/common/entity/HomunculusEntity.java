package ladysnake.requiem.common.entity;

import ladysnake.requiem.common.item.RequiemItems;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;

import javax.annotation.Nullable;

/**
 * Passive homunculus body capable of breeding with sulfur ("pixelgore:sulfur").
 * When bred, the baby inherits the average color of its parents, has a small body
 * and normal sized head, and naturally grows up over time.
 */
public class HomunculusEntity extends Animal implements HomunculusColorHolder {

    public static final EntityDataAccessor<Integer> DATA_SKIN_COLOR =
        SynchedEntityData.defineId(HomunculusEntity.class, EntityDataSerializers.INT);
    public static final EntityDataAccessor<String> DATA_SKIN_TONE =
        SynchedEntityData.defineId(HomunculusEntity.class, EntityDataSerializers.STRING);

    private static final EntityDimensions BABY_DIMENSIONS = EntityDimensions.scalable(0.45F, 0.55F).withEyeHeight(0.42F);

    public HomunculusEntity(EntityType<? extends HomunculusEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 20.0)
            .add(Attributes.MOVEMENT_SPEED, 0.20)
            .add(Attributes.ATTACK_DAMAGE, 2.0)
            .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SKIN_COLOR, 0);
        builder.define(DATA_SKIN_TONE, "");
    }

    @Override
    public int getSkinColor() {
        return this.entityData.get(DATA_SKIN_COLOR);
    }

    @Override
    public void setSkinColor(int color) {
        this.entityData.set(DATA_SKIN_COLOR, color);
    }

    @Override
    public String getSkinToneName() {
        return this.entityData.get(DATA_SKIN_TONE);
    }

    @Override
    public void setSkinToneName(String name) {
        this.entityData.set(DATA_SKIN_TONE, name == null ? "" : name);
    }

    @Override
    public void initializeSkinTone(Holder<Biome> biome) {
        HomunculusSkinToneGenerator.GeneratedSkinTone tone =
            HomunculusSkinToneGenerator.generateForBiome(biome, this.random);
        this.setSkinColor(tone.color());
        this.setSkinToneName(tone.name());
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType, @Nullable SpawnGroupData spawnGroupData) {
        if (this.getSkinColor() == 0) {
            this.initializeSkinTone(level.getBiome(this.blockPosition()));
        }
        return super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide() && this.getSkinColor() == 0) {
            this.initializeSkinTone(this.level().getBiome(this.blockPosition()));
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("SkinColor", this.getSkinColor());
        tag.putString("SkinTone", this.getSkinToneName());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("SkinColor")) {
            this.setSkinColor(tag.getInt("SkinColor"));
        }
        if (tag.contains("SkinTone")) {
            this.setSkinToneName(tag.getString("SkinTone"));
        }
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new PanicGoal(this, 1.25));
        this.goalSelector.addGoal(2, new BreedGoal(this, 1.0));
        this.goalSelector.addGoal(3, new TemptGoal(this, 1.1, HomunculusEntity::isBreedingSulfur, false));
        this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.8));
        this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 6.0F));
        this.goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    /**
     * Checks if the stack is sulfur: supports "pixelgore:sulfur", any sulfur item or tag, and sulfur cubes.
     */
    public static boolean isBreedingSulfur(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if ("pixelgore:sulfur".equals(id.toString()) || id.getPath().toLowerCase(java.util.Locale.ROOT).contains("sulfur")
                || stack.is(RequiemItems.SULFUR_CUBE)) {
            return true;
        }
        for (var tagKey : stack.getTags().toList()) {
            if (tagKey.location().getPath().contains("sulfur")) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return isBreedingSulfur(stack);
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack itemstack = player.getItemInHand(hand);
        if (isBreedingSulfur(itemstack)) {
            int age = this.getAge();
            if (!this.level().isClientSide() && age == 0 && this.canFallInLove()) {
                this.usePlayerItem(player, hand, itemstack);
                this.setInLove(player);
                return InteractionResult.SUCCESS;
            }

            if (this.isBaby()) {
                this.usePlayerItem(player, hand, itemstack);
                this.ageUp(getSpeedUpSecondsWhenFeeding(-age), true);
                return InteractionResult.sidedSuccess(this.level().isClientSide());
            }

            if (this.level().isClientSide()) {
                return InteractionResult.CONSUME;
            }
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean canMate(Animal otherAnimal) {
        if (otherAnimal == this) return false;
        if (!(otherAnimal instanceof HomunculusEntity homunculus)) return false;
        return this.isInLove() && homunculus.isInLove();
    }

    @Nullable
    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob otherParent) {
        HomunculusEntity baby = RequiemEntities.HOMUNCULUS.create(level);
        if (baby != null) {
            int parentColorA = this.getSkinColor();
            int parentColorB = (otherParent instanceof HomunculusColorHolder holder) ? holder.getSkinColor() : parentColorA;
            if (parentColorA == 0) parentColorA = 0xFFD1B594;
            if (parentColorB == 0) parentColorB = parentColorA;

            // Baby skin tone is chosen by the average of their parents' colors
            int babyColor = HomunculusSkinMath.lerpColor(0.5f, parentColorA, parentColorB);
            baby.setSkinColor(babyColor);
            baby.setSkinToneName("Offspring #" + Integer.toHexString(babyColor & 0xFFFFFF).toUpperCase());
        }
        return baby;
    }

    @Override
    public EntityDimensions getDefaultDimensions(Pose pose) {
        return this.isBaby() ? BABY_DIMENSIONS : super.getDefaultDimensions(pose);
    }

    @Override
    public float getVoicePitch() {
        return this.isBaby() ? 1.45F : 0.92F;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.VILLAGER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SPONGE_HIT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.VILLAGER_DEATH;
    }
}
