package juloo.keyboard2.suggestions;

import java.util.Arrays;
import java.util.List;
import juloo.cdict.Cdict;
import juloo.keyboard2.dict.Dictionaries;
import juloo.keyboard2.Config;
import juloo.keyboard2.ComposeKey;
import juloo.keyboard2.ComposeKeyData;

/** Keep track of the word being typed and provide suggestions for
    [CandidatesView]. */
public final class Suggestions
{
  Callback _callback;
  Config _config;
  boolean _enabled;

  /** Current suggestions. The best suggestion is at index [0]. */
  public String[] suggestions = new String[MAX_COUNT];
  /** Number of suggestions at the beginning of the [suggestions] array that
      are not [null]. */
  public int count = 0;
  public String emoji_suggestion = null;
  /** Optional source of smarter suggestions, see [Predictor]. */
  public Predictor predictor = null;
  /** Identifies the latest request to [predictor], older answers are dropped. */
  int _predict_seq = 0;
  /** Number of suggestions in [suggestions]. */
  public static final int MAX_COUNT = 3;

  public Suggestions(Callback c, Config conf)
  {
    _callback = c;
    _config = conf;
  }

  public void started()
  {
    _enabled = _config.editor_config.should_show_candidates_view;
    clear();
  }

  public void currently_typed_word(String word)
  {
    if (!_enabled)
      return;
    if (word.length() < 2 || _config.current_dictionary == null)
      clear();
    else
      query_suggestions(word);
    _callback.set_suggestions(this);
  }

  /** Same as [currently_typed_word(word)], then asks [predictor] (if any) and
      merges its answer in when it arrives. [context] is the text before the
      word, [partial] the part of the word before the cursor. */
  public void currently_typed_word(String word, String context, String partial)
  {
    currently_typed_word(word);
    if (predictor == null || !_enabled)
    {
      android.util.Log.d("CyberdeckClient", "predictor skipped: predictor="
          + (predictor != null) + " suggestions_enabled_for_field=" + _enabled);
      return;
    }
    final int seq = ++_predict_seq;
    predictor.request(context, partial, results -> {
      if (seq == _predict_seq)
        merge_predictions(results);
    });
  }

  /** Put [results] first, then the dictionary's suggestions, without
      duplicates. */
  void merge_predictions(String[] results)
  {
    String[] merged = new String[MAX_COUNT];
    int n = 0;
    for (int pass = 0; pass < 2; pass++)
    {
      String[] src = (pass == 0) ? results : suggestions;
      int src_count = (pass == 0) ? results.length : count;
      for (int i = 0; i < src_count && n < MAX_COUNT; i++)
      {
        String s = (src[i] == null) ? "" : src[i].trim();
        if (s.isEmpty() || contains_ignore_case(merged, n, s))
          continue;
        merged[n++] = s;
      }
    }
    if (n == 0)
      return;
    for (int i = 0; i < MAX_COUNT; i++)
      suggestions[i] = merged[i];
    count = n;
    _callback.set_suggestions(this);
  }

  static boolean contains_ignore_case(String[] a, int n, String s)
  {
    for (int i = 0; i < n; i++)
      if (a[i].equalsIgnoreCase(s))
        return true;
    return false;
  }

  void clear()
  {
    count = 0;
    for (int i = 0; i < MAX_COUNT; i++)
      suggestions[i] = null;
    emoji_suggestion = null;
  }

  int query_suggestions(String word)
  {
    Cdict dict = _config.current_dictionary;
    boolean first_char_upper = Character.isUpperCase(word.charAt(0));
    word = apply_substitutions(word);
    Cdict.Result r = dict.find(word);
    int i = 0;
    if (r.found)
      suggestions[i++] = dict.word(r.index);
    int[] suffixes = dict.suffixes(r, MAX_COUNT);
    // Disable distance search for small words
    int[] dist = (word.length() < 3 || i + 1 >= MAX_COUNT) ? NO_RESULTS :
      dict.distance(word, 1, MAX_COUNT);
    for (int j = 0; j < MAX_COUNT && i < MAX_COUNT; j++)
    {
      if (suffixes.length > j)
        suggestions[i++] = dict.word(suffixes[j]);
      if (dist.length > j && i < MAX_COUNT)
        suggestions[i++] = dict.word(dist[j]);
    }
    if (first_char_upper)
      capitalize_results(suggestions, i);
    emoji_suggestion = query_emoji(word); // word with substitutions applied
    count = i;
    return i;
  }

  static void capitalize_results(String[] s, int count)
  {
    for (int i = 0; i < count; i++)
      s[i] = s[i].substring(0, 1).toUpperCase() + s[i].substring(1);
  }

  String query_emoji(String word)
  {
    Cdict dict = _config.emoji_dictionary;
    // Disable emoji suggestion for short words
    if (dict == null || word.length() < 3)
      return null;
    Cdict.Result r = dict.find(word);
    if (r.found)
      return dict.word(r.index);
    int[] s = dict.suffixes(r, 1);
    if (s.length > 0)
      return dict.word(s[0]);
    return null;
  }

  /** Apply the same substitutions that were used when building the
      dictionaries to find word aliases. This catches missing diacritics for
      example. */
  String apply_substitutions(String w)
  {
    StringBuilder b = new StringBuilder(w);
    int len = w.length();
    for (int i = 0; i < len; i++)
    {
      char r =
        ComposeKey.transform_char(ComposeKeyData.substitutions, b.charAt(i));
      if (r != 0) b.setCharAt(i, r);
    }
    return b.toString();
  }

  static final int[] NO_RESULTS = new int[0];

  public static interface Callback
  {
    public void set_suggestions(Suggestions suggestions);
  }
}
