package com.mistrysiddh

/**
 * Where the app's data lives. Both values are public by design: the key can only do what
 * the row level security rules in supabase/schema.sql allow.
 */
object SupabaseConfig {
    const val URL = "https://yirimhtpebkojacwlgpt.supabase.co"
    const val KEY = "sb_publishable_rFc7H8UMGkOJcDCqEI_0-A_jlGeteZd"

    /** The app's own address that the browser returns to after a login. It must be in Supabase's redirect list. */
    const val REDIRECT = "com.mistrysiddh://login-callback"

    /** Show the Google button only once Google is switched on in Supabase. */
    const val GOOGLE = false
}
