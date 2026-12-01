package com.example.firebase

import com.google.firebase.database.FirebaseDatabase

private const val REALTIME_DATABASE_URL = "https://fir-83441-default-rtdb.firebaseio.com/"

fun realtimeDatabase(): FirebaseDatabase =
    if (REALTIME_DATABASE_URL.isBlank()) {
        FirebaseDatabase.getInstance()
    } else {
        FirebaseDatabase.getInstance(REALTIME_DATABASE_URL)
    }
