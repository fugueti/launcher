/*
 * Copyright 2021, Lawnchair
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package app.lawnchair.gestures.handlers

import android.content.Context
import app.fugueti.gestures.actions.ActionErrors
import app.lawnchair.LawnchairLauncher
import kotlin.coroutines.cancellation.CancellationException

sealed class GestureHandler(val context: Context) {
    abstract suspend fun onTrigger(launcher: LawnchairLauncher)

    /**
     * Fugueti: runs the action from a gesture. An action that fails (its app was removed, for
     * example) shows a message; an exception here would close the launcher, and Android then stops
     * its accessibility service until the user turns it off and on.
     */
    suspend fun run(launcher: LawnchairLauncher) {
        try {
            onTrigger(launcher)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ActionErrors.report(launcher, e)
        }
    }
}

class NoOpGestureHandler(context: Context) : GestureHandler(context) {
    override suspend fun onTrigger(launcher: LawnchairLauncher) = Unit
}
