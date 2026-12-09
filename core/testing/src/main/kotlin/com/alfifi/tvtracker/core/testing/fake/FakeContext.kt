package com.alfifi.tvtracker.core.testing.fake

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.view.Display
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files

/**
 * The only two Android answers a DataStore-backed store asks for: `applicationContext` and
 * `filesDir`. Everything else on the abstract surface throws, so an unexpected Android call in the
 * code under test fails loudly instead of returning a plausible default.
 *
 * The `preferencesDataStore` delegates memoize their store by files directory, so each instance
 * (each with its own real temp directory) gets its own store — every instance still gets a real one.
 */
class FakeContext(
    private val root: File = Files.createTempDirectory("tvtracker-sync-tests").toFile(),
) : Context() {

    override fun getApplicationContext(): Context = this

    override fun getFilesDir(): File = root

    override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean = unsupported()

    override fun checkCallingOrSelfPermission(permission: String): Int = unsupported()

    override fun checkCallingOrSelfUriPermission(uri: Uri?, modeFlags: Int): Int = unsupported()

    override fun checkCallingPermission(permission: String): Int = unsupported()

    override fun checkCallingUriPermission(uri: Uri?, modeFlags: Int): Int = unsupported()

    override fun checkPermission(permission: String, pid: Int, uid: Int): Int = unsupported()

    override fun checkSelfPermission(permission: String): Int = unsupported()

    override fun checkUriPermission(uri: Uri?, pid: Int, uid: Int, modeFlags: Int): Int = unsupported()

    override fun checkUriPermission(
        uri: Uri?,
        readPermission: String?,
        writePermission: String?,
        pid: Int,
        uid: Int,
        modeFlags: Int,
    ): Int = unsupported()

    override fun clearWallpaper(): Unit = unsupported()

    override fun createConfigurationContext(overrideConfiguration: Configuration): Context = unsupported()

    override fun createContextForSplit(splitName: String?): Context = unsupported()

    override fun createDeviceProtectedStorageContext(): Context = unsupported()

    override fun createDisplayContext(display: Display): Context = unsupported()

    override fun createPackageContext(packageName: String?, flags: Int): Context = unsupported()

    override fun databaseList(): Array<String> = unsupported()

    override fun deleteDatabase(name: String?): Boolean = unsupported()

    override fun deleteFile(name: String?): Boolean = unsupported()

    override fun deleteSharedPreferences(name: String?): Boolean = unsupported()

    override fun enforceCallingOrSelfPermission(permission: String, message: String?): Unit = unsupported()

    override fun enforceCallingOrSelfUriPermission(uri: Uri?, modeFlags: Int, message: String?): Unit = unsupported()

    override fun enforceCallingPermission(permission: String, message: String?): Unit = unsupported()

    override fun enforceCallingUriPermission(uri: Uri?, modeFlags: Int, message: String?): Unit = unsupported()

    override fun enforcePermission(permission: String, pid: Int, uid: Int, message: String?): Unit = unsupported()

    override fun enforceUriPermission(
        uri: Uri?,
        pid: Int,
        uid: Int,
        modeFlags: Int,
        message: String?,
    ): Unit = unsupported()

    override fun enforceUriPermission(
        uri: Uri?,
        readPermission: String?,
        writePermission: String?,
        pid: Int,
        uid: Int,
        modeFlags: Int,
        message: String?,
    ): Unit = unsupported()

    override fun fileList(): Array<String> = unsupported()

    override fun getApplicationInfo(): ApplicationInfo = unsupported()

    override fun getAssets(): AssetManager = unsupported()

    override fun getCacheDir(): File = unsupported()

    override fun getClassLoader(): ClassLoader = unsupported()

    override fun getCodeCacheDir(): File = unsupported()

    override fun getContentResolver(): ContentResolver = unsupported()

    override fun getDataDir(): File = unsupported()

    override fun getDatabasePath(name: String?): File = unsupported()

    override fun getDir(name: String?, mode: Int): File = unsupported()

    override fun getExternalCacheDir(): File? = unsupported()

    override fun getExternalCacheDirs(): Array<File> = unsupported()

    override fun getExternalFilesDir(type: String?): File? = unsupported()

    override fun getExternalFilesDirs(type: String?): Array<File> = unsupported()

    override fun getExternalMediaDirs(): Array<File> = unsupported()

    override fun getFileStreamPath(name: String?): File = unsupported()

    override fun getMainLooper(): Looper = unsupported()

    override fun getNoBackupFilesDir(): File = unsupported()

    override fun getObbDir(): File = unsupported()

    override fun getObbDirs(): Array<File> = unsupported()

    override fun getPackageCodePath(): String = unsupported()

    override fun getPackageManager(): PackageManager = unsupported()

    override fun getPackageName(): String = unsupported()

    override fun getPackageResourcePath(): String = unsupported()

    override fun getResources(): Resources = unsupported()

    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = unsupported()

    override fun getSystemService(name: String): Any = unsupported()

    override fun getSystemServiceName(serviceClass: Class<*>): String? = unsupported()

    override fun getTheme(): Resources.Theme = unsupported()

    override fun getWallpaper(): Drawable = unsupported()

    override fun getWallpaperDesiredMinimumHeight(): Int = unsupported()

    override fun getWallpaperDesiredMinimumWidth(): Int = unsupported()

    override fun grantUriPermission(toPackage: String?, uri: Uri?, modeFlags: Int): Unit = unsupported()

    override fun isDeviceProtectedStorage(): Boolean = unsupported()

    override fun moveDatabaseFrom(sourceContext: Context?, name: String?): Boolean = unsupported()

    override fun moveSharedPreferencesFrom(sourceContext: Context?, name: String?): Boolean = unsupported()

    override fun openFileInput(name: String?): FileInputStream = unsupported()

    override fun openFileOutput(name: String?, mode: Int): FileOutputStream = unsupported()

    override fun openOrCreateDatabase(
        name: String?,
        mode: Int,
        factory: SQLiteDatabase.CursorFactory?,
    ): SQLiteDatabase = unsupported()

    override fun openOrCreateDatabase(
        name: String?,
        mode: Int,
        factory: SQLiteDatabase.CursorFactory?,
        errorHandler: DatabaseErrorHandler?,
    ): SQLiteDatabase = unsupported()

    override fun peekWallpaper(): Drawable = unsupported()

    override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter?): Intent? = unsupported()

    override fun registerReceiver(
        receiver: BroadcastReceiver?,
        filter: IntentFilter?,
        flags: Int,
    ): Intent? = unsupported()

    override fun registerReceiver(
        receiver: BroadcastReceiver?,
        filter: IntentFilter?,
        broadcastPermission: String?,
        scheduler: Handler?,
    ): Intent? = unsupported()

    override fun registerReceiver(
        receiver: BroadcastReceiver?,
        filter: IntentFilter?,
        broadcastPermission: String?,
        scheduler: Handler?,
        flags: Int,
    ): Intent? = unsupported()

    override fun removeStickyBroadcast(intent: Intent?): Unit = unsupported()

    override fun removeStickyBroadcastAsUser(intent: Intent?, user: UserHandle?): Unit = unsupported()

    override fun revokeUriPermission(uri: Uri?, modeFlags: Int): Unit = unsupported()

    override fun revokeUriPermission(toPackage: String?, uri: Uri?, modeFlags: Int): Unit = unsupported()

    override fun sendBroadcast(intent: Intent?): Unit = unsupported()

    override fun sendBroadcast(intent: Intent?, receiverPermission: String?): Unit = unsupported()

    override fun sendBroadcastAsUser(intent: Intent?, user: UserHandle?): Unit = unsupported()

    override fun sendBroadcastAsUser(intent: Intent?, user: UserHandle?, receiverPermission: String?): Unit =
        unsupported()

    override fun sendOrderedBroadcast(intent: Intent?, receiverPermission: String?): Unit = unsupported()

    override fun sendOrderedBroadcast(
        intent: Intent,
        receiverPermission: String?,
        resultReceiver: BroadcastReceiver?,
        scheduler: Handler?,
        initialCode: Int,
        initialData: String?,
        initialExtras: Bundle?,
    ): Unit = unsupported()

    override fun sendOrderedBroadcastAsUser(
        intent: Intent?,
        user: UserHandle?,
        receiverPermission: String?,
        resultReceiver: BroadcastReceiver?,
        scheduler: Handler?,
        initialCode: Int,
        initialData: String?,
        initialExtras: Bundle?,
    ): Unit = unsupported()

    override fun sendStickyBroadcast(intent: Intent?): Unit = unsupported()

    override fun sendStickyBroadcastAsUser(intent: Intent?, user: UserHandle?): Unit = unsupported()

    override fun sendStickyOrderedBroadcast(
        intent: Intent?,
        resultReceiver: BroadcastReceiver?,
        scheduler: Handler?,
        initialCode: Int,
        initialData: String?,
        initialExtras: Bundle?,
    ): Unit = unsupported()

    override fun sendStickyOrderedBroadcastAsUser(
        intent: Intent?,
        user: UserHandle?,
        resultReceiver: BroadcastReceiver?,
        scheduler: Handler?,
        initialCode: Int,
        initialData: String?,
        initialExtras: Bundle?,
    ): Unit = unsupported()

    override fun setTheme(resid: Int): Unit = unsupported()

    override fun setWallpaper(bitmap: Bitmap?): Unit = unsupported()

    override fun setWallpaper(data: InputStream?): Unit = unsupported()

    override fun startActivities(intents: Array<out Intent>?): Unit = unsupported()

    override fun startActivities(intents: Array<out Intent>?, options: Bundle?): Unit = unsupported()

    override fun startActivity(intent: Intent?): Unit = unsupported()

    override fun startActivity(intent: Intent?, options: Bundle?): Unit = unsupported()

    override fun startForegroundService(service: Intent?): ComponentName? = unsupported()

    override fun startInstrumentation(
        className: ComponentName,
        profileFile: String?,
        arguments: Bundle?,
    ): Boolean = unsupported()

    override fun startIntentSender(
        intent: IntentSender?,
        fillInIntent: Intent?,
        flagsMask: Int,
        flagsValues: Int,
        extraFlags: Int,
    ): Unit = unsupported()

    override fun startIntentSender(
        intent: IntentSender?,
        fillInIntent: Intent?,
        flagsMask: Int,
        flagsValues: Int,
        extraFlags: Int,
        options: Bundle?,
    ): Unit = unsupported()

    override fun startService(service: Intent?): ComponentName? = unsupported()

    override fun stopService(service: Intent?): Boolean = unsupported()

    override fun unbindService(conn: ServiceConnection): Unit = unsupported()

    override fun unregisterReceiver(receiver: BroadcastReceiver?): Unit = unsupported()

    private fun unsupported(): Nothing =
        throw UnsupportedOperationException("FakeContext only answers applicationContext and filesDir")
}
