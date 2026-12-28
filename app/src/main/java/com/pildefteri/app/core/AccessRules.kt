package com.pildefteri.app.core

object AccessRules {
    fun isShizukuReaderUid(uid: Int?): Boolean = uid == 0 || uid == 2000
    fun isRootReaderUid(uid: Int?): Boolean = uid == 0
}
