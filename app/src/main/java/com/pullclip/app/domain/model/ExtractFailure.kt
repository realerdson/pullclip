package com.pullclip.app.domain.model

/** Why the on-device extractor couldn't find a downloadable file behind a link. */
enum class ExtractFailure {
    LOGIN_REQUIRED, PRIVATE, AGE_RESTRICTED, REGION, UNAVAILABLE, RATE_LIMITED,
    /** The post has no file PullClip can save (e.g. a photo post, or only a stream). */
    NO_FILE,
    UNSUPPORTED, OTHER,
}
