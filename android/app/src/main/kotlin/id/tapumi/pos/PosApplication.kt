package id.tapumi.pos

import android.app.Application
import id.tapumi.pos.db.PosDatabase

/** Manual DI root (docs/ANDROID.md → Stack): singletons live here and are passed down explicitly. */
class PosApplication : Application() {
    val database: PosDatabase by lazy { PosDatabase.open(this) }
}
