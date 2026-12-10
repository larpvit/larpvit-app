package me.larpvit

import android.app.Application
import me.larpvit.data.Repo

/** Release builds never show demo data. */
internal object Demo {
    fun maybeShow(app: Application, repo: Repo) = Unit
}
