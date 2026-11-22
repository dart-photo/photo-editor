package app.lumen.editor.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GalleryAppsTest {
    @Test fun picksThePhonesOwnGallery() {
        assertEquals("com.sec.android.gallery3d", GalleryApps.pick(listOf("com.google.android.apps.photos", "com.sec.android.gallery3d", "com.zing.zalo")))
        assertEquals("com.miui.gallery", GalleryApps.pick(listOf("com.miui.gallery", "com.android.documentsui")))
        assertEquals("com.coloros.gallery3d", GalleryApps.pick(listOf("com.coloros.gallery3d")))
    }

    // Google Photos (cloud), file pickers and chat apps are never used: they bring cloud or app junk images.
    @Test fun neverPicksCloudFilePickersOrOtherApps() {
        assertNull(GalleryApps.pick(listOf("com.google.android.apps.photos", "com.android.documentsui", "com.zing.zalo", "com.facebook.orca")))
        assertNull(GalleryApps.pick(emptyList()))
    }
}
