package blcosmetics.emote;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;

/**
 * What an emote's own code ({@link EmoteEffects}) can do to the emoting player: Badlion's {@code eh_1}
 * (research/src/net/badlion/a/eh_1.java), implemented for a player's emote by {@code r_0} (r_0.java), here by
 * {@link EmoteController}'s context. Positions are world coordinates; the vector returned by {@link #position} is the
 * controller's own ({@code o_0.cA}), overwritten by the next call, as in Badlion.
 */
public interface EmoteContext {
  /** {@code a(eb, x, y, z, partial)} = {@code o_0.a(pr, eb, ...)}: a point in the bone's space, in the world. */
  Vec4 position(Bobj.Bone bone, float x, float y, float z, float partial);

  /** {@code q(name)}: a mesh's settings (a prop's, loaded first by {@link #loadProp}), or null. */
  ModelConfig.Mesh mesh(String name);

  /** {@code db.fk().ah(prop)}: loads a prop's meshes into the models (once). */
  void loadProp(String prop);

  /** {@code a(eb)}: multiplies the bone's pose onto the current matrix. */
  void multiply(Bobj.Bone bone);

  /** {@code cF()}: the emoting entity's position and look ({@code WN}, {@code lO/lP/lQ}). */
  double[] entity();

  /** {@code a(vh)}, {@code o(f)}, {@code l(b)}: the held item override ({@code o_0.cE}), its scale ({@code cF}) and hand ({@code cG}). */
  void heldItem(ItemStack stack);

  void heldScale(float scale);

  void rightHand(boolean right);

  /** {@code a(aol, x, y, z, vx, vy, vz)}: a particle in the world. */
  void particle(EmoteParticle type, double x, double y, double z, double vx, double vy, double vz);

  /** {@code a(vh, x, y, z, vx, vy, vz)}: an item's (or block's) break particle. */
  void itemParticle(ItemStack stack, double x, double y, double z, double vx, double vy, double vz);

  /** {@code b(vh)}: a block item's block, drawn at the current matrix. */
  void block(ItemStack stack);

  /** {@code b(x, y, z, vx, vy, vz)}: a thrown snowball, spawned at the next tick. */
  void snowball(double x, double y, double z, double vx, double vy, double vz);

  /** {@code a(x, y, z, vx, vy, vz, VO)}: a firework explosion ({@code World.makeFireworks}); nothing for a null tag. */
  void firework(double x, double y, double z, double vx, double vy, double vz, NbtCompound tag);

  /** {@code db.minecraft.kA().z(x, y, z)}: a client-only pig without AI; {@code m(pig)} removes it. */
  Object spawnPig(float x, float y, float z);

  void removePig(Object pig);

  /** The pig's position ({@code UJ.lO/lP/lQ}). */
  double[] pigPosition(Object pig);
}
