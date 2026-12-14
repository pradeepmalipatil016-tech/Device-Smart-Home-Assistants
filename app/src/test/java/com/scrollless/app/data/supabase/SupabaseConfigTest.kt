package com.scrollless.app.data.supabase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseConfigTest {
    @Test fun missingUrlIsRejected() {
        assertEquals("SUPABASE_URL is missing. Add it to local.properties.", SupabaseConfig("", "publishable").validate())
    }

    @Test fun missingKeyIsRejected() {
        assertEquals("SUPABASE_PUBLISHABLE_KEY is missing. Add it to local.properties.", SupabaseConfig("https://project.supabase.co", "").validate())
    }

    @Test fun privilegedKeyIsRejected() {
        assertEquals("A privileged Supabase key is not allowed in the Android app.", SupabaseConfig("https://project.supabase.co", "service_role_secret").validate())
    }

    @Test fun validPublishableConfigurationIsAccepted() {
        assertNull(SupabaseConfig("https://project.supabase.co", "sb_publishable_example").validate())
    }
}
