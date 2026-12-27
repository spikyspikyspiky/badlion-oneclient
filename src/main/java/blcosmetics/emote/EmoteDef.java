package blcosmetics.emote;

import java.util.List;

/**
 * One emotes.json entry: {@code Emote} and {@code PropEmote} (research/src/net/badlion/clientcommon/emotes/emotes/
 * Emote.java:23-39, PropEmote.java:19). Shared by every player like Badlion's, including its quirk that starting an
 * emote rewrites the shared {@code looping} ({@link #setInfinite}, {@link #resetLoops}).
 */
public final class EmoteDef {
  public final String classImpl, id, title, nextId;
  final int jsonLooping;
  public volatile int looping;
  public volatile boolean supportsRunning;
  /** {@code PropEmote.props}, empty for other classes. */
  public final List<String> props;

  EmoteDef(String classImpl, String id, String title, int looping, boolean supportsRunning, String nextId, List<String> props) {
    this.classImpl = classImpl;
    this.id = id;
    this.title = title;
    this.jsonLooping = looping;
    this.looping = looping;
    this.supportsRunning = supportsRunning;
    this.nextId = nextId;
    this.props = props;
  }

  private EmoteEffects.Effect effect;

  /** The emote's own code ({@code classImpl}), made on first use: one instance per entry, shared like Badlion's. */
  public synchronized EmoteEffects.Effect effect() {
    if (effect == null) effect = EmoteEffects.of(classImpl, props);
    return effect;
  }

  /** {@code getActionName()}: {@code "emote_" + id}; PresentEmote's {@code :bad} suffix (its item is always -1). */
  String actionName() {
    return "emote_" + id + (classImpl.endsWith(".PresentEmote") ? ":bad" : "");
  }

  /** {@code getRepetitions()}. */
  int repetitions() {
    return looping != -1 ? looping : Integer.MAX_VALUE;
  }

  void setInfinite() {
    looping = Integer.MAX_VALUE;
  }

  /** {@code resetLoops()}: back to emotes.json's {@code looping} ({@code ek_2.b} reads {@code oW}). */
  void resetLoops() {
    looping = jsonLooping;
  }
}
