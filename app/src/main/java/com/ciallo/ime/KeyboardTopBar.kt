package com.ciallo.ime

internal enum class KeyboardTopBar {
    TOOLS,
    CANDIDATES;

    companion object {
        fun forContent(visibleCandidateCount: Int): KeyboardTopBar =
            if (visibleCandidateCount > 0) CANDIDATES else TOOLS
    }
}
