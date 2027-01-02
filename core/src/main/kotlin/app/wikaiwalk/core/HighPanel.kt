package app.wikaiwalk.core

/** Says how long the panel stays high, after the user has made it high to read a place or its story. */
class HighPanel {
    private var place: String? = null
    private var wasTold = false
    private var isFirst = true

    /**
     * The open [place], null without one, and whether its story is told now. Returns false when the panel has to be
     * small again: the story is over, the place is closed or another one is open. On a tour, the next story goes on
     * in the high panel.
     */
    fun staysHigh(place: String?, isTold: Boolean, isTour: Boolean): Boolean {
        val isSame = place == this.place
        val stays = when {
            isFirst -> true
            isSame -> !wasTold || isTold || isTour
            else -> isTour && wasTold && (place == null || isTold)
        }
        isFirst = false
        this.place = place
        // Between two stories of a tour no place is open.
        wasTold = isTold || isTour && wasTold && (isSame || place == null)
        return stays
    }

    /** The app opens this [place] in the high panel by itself, so it is not one that takes the height away. */
    fun opensHigh(place: String) {
        isFirst = false
        this.place = place
        wasTold = false
    }
}
