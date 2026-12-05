package juloo.keyboard2.suggestions;

import java.util.function.Consumer;

/** An optional source of smarter suggestions (next word, typo correction)
    that answers asynchronously. See [juloo.keyboard2.predict.PredictorClient]
    for the one implementation: it talks to a separate companion app, if one
    is installed. */
public interface Predictor
{
  /** [context] is the text before the word being typed, [partial] the part of
      the word before the cursor (empty to predict the next word). [cb] is
      called on the main thread with suggestions, best first. It may never be
      called (no companion app, or a newer request replaced this one). */
  void request(String context, String partial, Consumer<String[]> cb);
}
