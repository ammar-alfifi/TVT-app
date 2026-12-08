package com.alfifi.tvtracker.core.domain.recommendation

/**
 * The published rules behind «مختار لك» — the numbers, not just the shape.
 *
 * The contract lives in `docs/RECOMMENDATIONS.md` and this object is its executable copy: the
 * ranker reads every tuning value from here, so a change can only reach the screen by changing the
 * published policy, and `RecommendationPolicyTest` fails the build when the two drift apart.
 *
 * Kept apart from [RecommendationRanker] because the ranker's job is ranking; publishing its
 * constants is a separate duty — the one the user can audit («لماذا هذا؟»).
 */
object RecommendationPolicy {

    // ── Evidence thresholds ──────────────────────────────────────────────────────────────────

    /** Sum of decayed affinity below which the local profile cannot claim a taste (cold start). */
    const val COLD_STRENGTH = 0.5

    /** Sum of decayed affinity at which the profile is trusted to tune the whole score. */
    const val STRONG_STRENGTH = 5.0

    /** A tracked title becomes an anchor («مشابه لـ …») only above this decayed affinity. */
    const val MIN_ANCHOR_AFFINITY = 0.45

    /** Genres below this accumulated weight are noise, not a favourite. */
    const val MIN_GENRE_WEIGHT = 0.1

    /** How many of a title's genres are averaged into its genre match (the strongest ones). */
    const val TOP_GENRE_MATCHES = 2

    // ── Source boosts: the price of the evidence behind a candidate ──────────────────────────

    /** Candidate returned by TMDB's `/recommendations` for a title the user tracked. */
    const val ANCHOR_BOOST = 0.28

    /** Candidate found in the cached details payload (offline item-to-item evidence). */
    const val CACHED_BOOST = 0.22

    /** Candidate discovered by a favourite genre. */
    const val GENRE_BOOST = 0.16

    /** Candidate that is merely trending. */
    const val TRENDING_BOOST = 0.03

    // ── Score weights (warm profile) ─────────────────────────────────────────────────────────

    const val GENRE_WEIGHT = 0.34
    const val DECADE_WEIGHT = 0.10
    const val RUNTIME_WEIGHT = 0.08
    const val QUALITY_WEIGHT = 0.18
    const val PROVIDER_RANK_WEIGHT = 0.07

    /** Multiplier on the strongest dislike a candidate's genres carry. */
    const val DISLIKE_PENALTY = 1.0

    /** Multiplier on the local taste when the profile is only [RecommendationConfidence.GROWING]. */
    const val GROWING_TASTE_MULTIPLIER = 0.6

    /** Multiplier on the anchor boost while the profile is only growing. */
    const val GROWING_ANCHOR_MULTIPLIER = 0.8

    // ── Diversity and exploration ────────────────────────────────────────────────────────────

    /** Penalty for the first repeat of the same primary genre inside one row. */
    const val GENRE_OVERUSE_PENALTY = 0.65

    /** Added penalty per further repeat of that genre. */
    const val GENRE_REPEAT_PENALTY = 0.08

    /** Penalty per repeat of the same release decade. */
    const val DECADE_REPEAT_PENALTY = 0.02

    /** Share of the row reserved for titles outside the user's genres («تنويع»). */
    const val EXPLORATION_RATIO = 0.15

    /** Below this row length there are no exploration slots: a 6-item row would lose its point. */
    const val MIN_EXPLORATION_LIMIT = 8

    // ── Quality (IMDb snapshot, Bayesian-shrunk) ─────────────────────────────────────────────

    /** Prior rating, in stars, for a title with no votes: the score guards against 10/10 with 4 votes. */
    const val QUALITY_PRIOR = 6.8

    /** Weight of the prior, in votes. */
    const val QUALITY_PRIOR_VOTES = 400.0

    // ── Taste memory ─────────────────────────────────────────────────────────────────────────

    /** Days after which a signal keeps half of its weight. */
    const val DECAY_HALF_LIFE_DAYS = 60.0

    /** A signal never fades below this share — old taste is weak, never forgotten. */
    const val DECAY_FLOOR = 0.3

    // ── Mechanical scales ────────────────────────────────────────────────────────────────────

    /** Provider rank is linear over this many entries, then treated as the tail. */
    const val PROVIDER_RANK_WINDOW = 20.0

    /** Runtime distance, in minutes, at which the runtime term reaches zero. */
    const val RUNTIME_TOLERANCE_MINUTES = 120.0

    /** Neutral value for any signal the candidate does not carry. */
    const val NEUTRAL = 0.5
}
