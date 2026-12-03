package com.github.vgirotto.prism.model

/** Which file paths printed by an agent a chat terminal turns into links. */
enum class FileLinks {
    /** Every path to an existing file. */
    ALL,

    /** Only paths that name a line, such as `path:42` or `path#L42`. */
    WITH_LINE,

    /** No paths. */
    NONE,
}
