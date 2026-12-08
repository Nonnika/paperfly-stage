package cn.paperfly.workbench.home.data

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ComponentInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.icu.text.Transliterator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import cn.paperfly.workbench.live.PackageEvents
import java.util.Collections
import java.util.LinkedHashSet
import java.util.Locale
import java.util.concurrent.Executors

/** Process-local launcher directory. Labels, search keys, and visible icons publish independently. */
internal class AppCatalog private constructor(context: Context) {
    interface Observer {
        fun directoryChanged(snapshot: Snapshot)
        fun iconChanged(component: String)
        fun installDatesChanged()
    }

    enum class State { LOADING, READY, FAILED }

    class Entry(
        @JvmField val name: String,
        @JvmField val component: String,
        @JvmField val packageName: String,
        romanized: String,
    ) {
        @JvmField val nameKey: String = romanized.uppercase(Locale.ROOT).trim()
        @JvmField val section: String
        @JvmField val searchKey: String

        init {
            section = if (nameKey.isNotEmpty() && nameKey[0] in 'A'..'Z') nameKey.substring(0, 1) else "#"
            val initials = StringBuilder()
            for (word in nameKey.split(WHITESPACE)) {
                if (word.isNotEmpty()) initials.append(word[0])
            }
            searchKey = (name + " " + packageName + " " + nameKey + " " +
                nameKey.replace(" ", "") + " " + initials).lowercase(Locale.ROOT)
        }

        private companion object {
            val WHITESPACE = Regex("\\s+")
        }
    }

    class Snapshot(
        @JvmField val entries: List<Entry>,
        @JvmField val state: State,
        @JvmField val indexing: Boolean,
    )

    private class Icon(drawable: Drawable?) {
        @JvmField val state: Drawable.ConstantState? = drawable?.constantState
    }

    private val ownPackage: String = context.packageName
    private val resources: Resources = context.resources
    private val packages: PackageManager = context.packageManager
    private val main = Handler(Looper.getMainLooper())
    private val directoryWorker = Executors.newSingleThreadExecutor()
    private val iconWorker = Executors.newFixedThreadPool(2)
    private val observers = LinkedHashSet<Observer>()
    private val icons = LruCache<String, Icon>(128)
    private val pendingIcons = HashMap<String, Int>()
    @Volatile
    private var generation = 0
    @Volatile
    private var iconGeneration = 0
    private var snapshot = Snapshot(emptyList(), State.LOADING, false)
    private var locale: String? = null
    private var started = false
    private var readingInstalls = false
    private var hasInstallDates = false
    private var installDates: Map<String, Long> = emptyMap()
    private var latin: Transliterator? = null

    init {
        // Both observers live for the process so editors outside Stage share the same cache.
        PackageEvents(context) { invalidate() }
        val localeChanges = object : BroadcastReceiver() {
            override fun onReceive(ignored: Context?, intent: Intent?) {
                invalidate()
            }
        }
        val filter = IntentFilter(Intent.ACTION_LOCALE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(localeChanges, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(localeChanges, filter)
        }
    }

    fun current(): Snapshot = snapshot

    fun prewarm() {
        val currentLocale = resources.configuration.locales.toLanguageTags()
        if (started && currentLocale == locale) return
        locale = currentLocale
        reload()
    }

    private fun invalidate() {
        iconGeneration++
        icons.evictAll()
        pendingIcons.clear()
        if (started) {
            locale = resources.configuration.locales.toLanguageTags()
            reload()
        }
    }

    fun retry() {
        reload()
    }

    fun observe(observer: Observer) {
        observers.add(observer)
        observer.directoryChanged(snapshot)
        prewarm()
        if (snapshot.state == State.FAILED || snapshot.state == State.READY && snapshot.entries.isEmpty()) reload()
    }

    fun removeObserver(observer: Observer) {
        observers.remove(observer)
    }

    private fun reload() {
        started = true
        val version = ++generation
        installDates = emptyMap()
        hasInstallDates = false
        readingInstalls = false
        publish(Snapshot(snapshot.entries, State.LOADING, false))
        directoryWorker.execute { loadDirectory(version) }
    }

    private fun loadDirectory(version: Int) {
        if (version != generation) return
        val entries = ArrayList<Entry>()
        try {
            val launchers = AppLaunchEntries.launcherIntent()
            val seen = HashSet<String>()
            for (result in packages.queryIntentActivities(launchers, 0)) {
                if (version != generation) return
                val activity: ComponentInfo = result.activityInfo
                if (!AppLaunchEntries.isPublicEntry(result.activityInfo) ||
                    ownPackage == activity.packageName || !seen.add(activity.packageName)
                ) {
                    continue
                }
                val component = AppLaunchEntries.component(result.activityInfo).flattenToString()
                var name = activity.packageName
                try {
                    val label = result.loadLabel(packages)
                    if (label != null && label.isNotEmpty()) name = label.toString()
                } catch (missingLabel: RuntimeException) {
                    Log.d("AppCatalog", "Launcher label unavailable for $component", missingLabel)
                }
                entries.add(Entry(name, component, activity.packageName, name))
            }
        } catch (error: RuntimeException) {
            Log.w("AppCatalog", "Launcher query failed", error)
            main.post {
                if (version == generation) publish(Snapshot(snapshot.entries, State.FAILED, false))
            }
            return
        }
        val labels = Collections.unmodifiableList(entries)
        main.post {
            if (version == generation) publish(Snapshot(labels, State.READY, labels.isNotEmpty()))
        }
        if (labels.isEmpty() || version != generation) return
        val indexed = ArrayList<Entry>(entries.size)
        try {
            val transliterator = latin ?: Transliterator.getInstance("Han-Latin; Latin-ASCII").also { latin = it }
            for (entry in entries) {
                if (version != generation) return
                indexed.add(
                    Entry(entry.name, entry.component, entry.packageName, transliterator.transliterate(entry.name)),
                )
            }
        } catch (error: RuntimeException) {
            Log.w("AppCatalog", "Pinyin index unavailable", error)
            indexed.clear()
            indexed.addAll(labels)
        }
        main.post {
            if (version == generation) publish(Snapshot(Collections.unmodifiableList(indexed), State.READY, false))
        }
    }

    private fun publish(changed: Snapshot) {
        snapshot = changed
        for (observer in ArrayList(observers)) observer.directoryChanged(changed)
    }

    fun icon(component: String, resources: Resources, request: Boolean): Drawable? {
        icons.get(component)?.let { return it.state?.newDrawable(resources)?.mutate() }
        if (!request) return null
        val version = iconGeneration
        if (pendingIcons.putIfAbsent(component, version) == null) {
            iconWorker.execute {
                if (version != iconGeneration) return@execute
                var drawable: Drawable? = null
                try {
                    val name = ComponentName.unflattenFromString(component)
                    if (name != null) drawable = packages.getActivityIcon(name)
                } catch (ignored: PackageManager.NameNotFoundException) {
                    // A package can disappear while a cached entry is still onscreen.
                } catch (ignored: RuntimeException) {
                }
                val icon = Icon(drawable)
                main.post {
                    if (version != iconGeneration) return@post
                    pendingIcons.remove(component)
                    icons.put(component, icon)
                    for (observer in ArrayList(observers)) observer.iconChanged(component)
                }
            }
        }
        return null
    }

    fun installDates(): Map<String, Long> = installDates

    fun readingInstallDates(): Boolean = readingInstalls

    fun loadInstallDates() {
        if (snapshot.state != State.READY || snapshot.entries.isEmpty() || hasInstallDates || readingInstalls) return
        val version = generation
        val entries = snapshot.entries
        readingInstalls = true
        directoryWorker.execute {
            val dates = HashMap<String, Long>()
            for (entry in entries) {
                if (version != generation) return@execute
                try {
                    dates[entry.packageName] = packages.getPackageInfo(entry.packageName, 0).firstInstallTime
                } catch (ignored: PackageManager.NameNotFoundException) {
                    // Unknown dates fall back to name order.
                } catch (ignored: RuntimeException) {
                }
            }
            main.post {
                if (version != generation) return@post
                installDates = Collections.unmodifiableMap(dates)
                readingInstalls = false
                hasInstallDates = true
                for (observer in ArrayList(observers)) observer.installDatesChanged()
            }
        }
    }

    companion object {
        @Volatile
        private var instance: AppCatalog? = null

        @JvmStatic
        @Synchronized
        fun get(context: Context): AppCatalog =
            instance ?: AppCatalog(context.applicationContext).also { instance = it }
    }
}
