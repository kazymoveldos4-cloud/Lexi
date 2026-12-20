package kz.lexi.core.model

/** Current award for a new answer. Historical events retain their persisted XP. */
val ReviewRating.awardXp: Int
    get() = when (this) {
        ReviewRating.AGAIN -> 0
        ReviewRating.HARD -> 5
        ReviewRating.GOOD -> 10
        ReviewRating.EASY -> 15
    }
