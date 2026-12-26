package dev.xgimitv.home

import android.content.Intent
import dev.xgimitv.home.core.ha.HaCommand
import dev.xgimitv.home.core.ha.HaCommands
import dev.xgimitv.home.core.ha.Refusal
import dev.xgimitv.home.core.ha.WindowAccess
import dev.xgimitv.home.core.home.NavStack
import dev.xgimitv.home.core.home.Position
import dev.xgimitv.home.core.home.PositionCodec
import dev.xgimitv.home.core.home.Spot
import dev.xgimitv.home.core.message.LogEntry
import dev.xgimitv.home.data.InstalledApp

/** Carries out the commands of Home Assistant, with or without the activity (AC-5). The main thread's. */
class HaActions(private val app: HaloApp) {
    /** Null when [command] was carried out; else why it was not, with nothing touched. */
    fun run(command: HaCommand): Refusal? {
        val found = (command as? HaCommand.LaunchApp)?.let { app.catalog.load()[it.packageName] }
        val access = WindowAccess(
            serviceOn = app.access.homeKeyServiceOn(),
            haloInFront = app.saverInFront || app.home?.inView == true,
            haloIsHome = app.access.homeIsOurs(),
        )
        HaCommands.refusal(command, { found?.packageName == it }, access)?.let { return it }
        app.endSaver?.invoke()
        when (command) {
            // Not refused, so the app was found.
            is HaCommand.LaunchApp -> launch(found!!)
            is HaCommand.OpenInput -> {
                val home = app.home
                when {
                    home != null -> home.openInput(command.input)
                    app.opener.input(command.input, app.device.probe()) -> app.ha.selectedInput(command.input.name)
                    else -> log("Не удалось открыть ${command.input.label}")
                }
            }
            HaCommand.GoHome -> goHome(access)
        }
        return null
    }

    private fun launch(found: InstalledApp) {
        val home = app.home
        if (home != null) {
            home.openFromHa(found)
        } else if (app.opener.app(found)) {
            app.ha.openedApp(found.packageName)
            storeLeave(found.packageName)
        } else {
            log("Не удалось открыть ${found.label}")
        }
    }

    /** The record the next start reads, so that it knows what was left; what an older one held is kept. */
    private fun storeLeave(packageName: String) {
        val saved = PositionCodec.decode(app.store.takePosition(), app.boot, app.build)
        val position = saved?.copy(closed = packageName, closedKey = null)
            ?: Position(boot = app.boot, build = app.build, nav = NavStack.EMPTY, top = Spot(), closed = packageName)
        app.store.savePosition(PositionCodec.encode(position))
    }

    /** As the HOME key (D-10): where Halo TV is Home, by default or by redirect, it is started by name. */
    private fun goHome(access: WindowAccess) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        if (access.haloIsHome || access.serviceOn) intent.setClass(app, MainActivity::class.java)
        if (!app.opener.start(intent)) log("Не удалось открыть главный экран")
    }

    private fun log(text: String) {
        app.store.log = app.store.log.add(LogEntry(System.currentTimeMillis(), MainActivity.APP_SOURCE, text))
    }
}
