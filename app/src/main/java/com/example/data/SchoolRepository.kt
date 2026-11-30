package com.example.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object SchoolRepository {
    private const val PREFS_NAME = "ideal_school_secure_store_v2"
    private const val KEY_USERS = "users"
    private const val KEY_PASSWORDS = "password_hashes"
    private const val KEY_CRED_KEYS = "credential_keys"
    private const val KEY_LOCKOUTS = "login_lockouts"
    private const val KEY_STUDENTS = "students"
    private const val KEY_TEACHERS = "teachers"
    private const val KEY_ATTENDANCE = "attendance"
    private const val KEY_FEES = "fees"
    private const val KEY_HOMEWORK = "homework"
    private const val KEY_EXAMS = "exams"
    private const val KEY_NOTICES = "notices"
    private const val KEY_LEAVES = "leaves"
    private const val KEY_DIARY = "diary_entries"
    private const val KEY_TEACHER_LEAVES = "teacher_leaves"
    private const val KEY_AUDIT = "audit_logs"

    private const val ADMIN_LOGIN_ID = "ADM001"
    private const val ADMIN_DEFAULT_PASS = "admin123"
    private const val PBKDF2_ITERATIONS = 10_000
    private val LOGIN_ID_REGEX = Regex("^[A-Z0-9_\\-]{3,32}$")

    private var prefs: SharedPreferences? = null
    private var cloudSync: FirestoreSyncEngine? = null
    private var initialized = false
    private val fullStudentProfiles = mutableMapOf<String, Student>()
    private val idSequence = AtomicLong(1L)
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var syncErrorCollectorJob: Job? = null

    private fun nextId(prefix: String): String =
        "${prefix}_${System.currentTimeMillis()}_${idSequence.getAndIncrement()}"

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    // Only Super Admin exists by default. All Student, Teacher & Parent accounts MUST be created by Admin.
    private val defaultAdminUser = User(
        uid = "u_adm1",
        loginId = ADMIN_LOGIN_ID,
        name = "Super Admin (Ideal Public School)",
        role = UserRole.SUPER_ADMIN,
        status = AccountStatus.ACTIVE
    )

    private val _users = MutableStateFlow<List<User>>(listOf(defaultAdminUser))
    val users: StateFlow<List<User>> = _users.asStateFlow()

    private val _students = MutableStateFlow<List<Student>>(emptyList())
    val students: StateFlow<List<Student>> = _students.asStateFlow()

    private val _teachers = MutableStateFlow<List<Teacher>>(emptyList())
    val teachers: StateFlow<List<Teacher>> = _teachers.asStateFlow()

    private val _attendance = MutableStateFlow<List<AttendanceRecord>>(emptyList())
    val attendance: StateFlow<List<AttendanceRecord>> = _attendance.asStateFlow()

    private val _fees = MutableStateFlow<List<FeeRecord>>(emptyList())
    val fees: StateFlow<List<FeeRecord>> = _fees.asStateFlow()

    private val _homework = MutableStateFlow<List<Homework>>(emptyList())
    val homework: StateFlow<List<Homework>> = _homework.asStateFlow()

    private val _exams = MutableStateFlow<List<ExamResult>>(emptyList())
    val exams: StateFlow<List<ExamResult>> = _exams.asStateFlow()

    private val _notices = MutableStateFlow<List<Notice>>(
        listOf(
            Notice(
                "n_welcome",
                "Welcome to Ideal Public School Portal",
                "Bataganj, Digha, Patna-18. Only school-issued Login IDs and Passwords created by the Admin are authorized for login.",
                "ALL",
                todayDate(),
                "School Administration"
            )
        )
    )
    val notices: StateFlow<List<Notice>> = _notices.asStateFlow()

    private val _leaveRequests = MutableStateFlow<List<LeaveRequest>>(emptyList())
    val leaveRequests: StateFlow<List<LeaveRequest>> = _leaveRequests.asStateFlow()

    private val _diaryEntries = MutableStateFlow<List<DiaryEntry>>(emptyList())
    val diaryEntries: StateFlow<List<DiaryEntry>> = _diaryEntries.asStateFlow()

    private val _teacherLeaveRequests = MutableStateFlow<List<TeacherLeaveRequest>>(emptyList())
    val teacherLeaveRequests: StateFlow<List<TeacherLeaveRequest>> = _teacherLeaveRequests.asStateFlow()

    private val _cloudConnected = MutableStateFlow(false)
    val cloudConnected: StateFlow<Boolean> = _cloudConnected.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _auditLogs = MutableStateFlow<List<AuditLog>>(
        listOf(
            AuditLog(
                "l_init",
                "SYSTEM_INIT",
                "System",
                "All",
                "Initialized Ideal Public School (Bataganj, Digha, Patna-18) Admin-Controlled Login System."
            )
        )
    )
    val auditLogs: StateFlow<List<AuditLog>> = _auditLogs.asStateFlow()

    // Stores PBKDF2-HMAC-SHA256 password hashes keyed by uppercase Login ID
    private val passwordHashes = mutableMapOf(
        ADMIN_LOGIN_ID to hashPassword(ADMIN_LOGIN_ID, ADMIN_DEFAULT_PASS)
    )

    // Stores 64-hex cryptographic credential keys keyed by uppercase Login ID
    private val accountCredentialKeys = mutableMapOf(
        ADMIN_LOGIN_ID to deriveCredentialKey(
            ADMIN_LOGIN_ID,
            hashPassword(ADMIN_LOGIN_ID, ADMIN_DEFAULT_PASS)
        )
    )

    private val _isDefaultAdminPasswordActive = MutableStateFlow(true)
    val isDefaultAdminPasswordActive: StateFlow<Boolean> = _isDefaultAdminPasswordActive.asStateFlow()

    private val failedAttempts = mutableMapOf<String, Int>()
    private val lockoutTime = mutableMapOf<String, Long>()

    fun clearLastSyncError() {
        _lastSyncError.value = null
        cloudSync?.clearLastSyncError()
    }

    fun isUsingDefaultAdminPassword(): Boolean = computeIsUsingDefaultAdminPassword()

    private fun computeIsUsingDefaultAdminPassword(): Boolean {
        val stored = passwordHashes[ADMIN_LOGIN_ID] ?: return true
        val defaultPbkdf2 = hashPassword(ADMIN_LOGIN_ID, ADMIN_DEFAULT_PASS)
        val defaultLegacy = hashPasswordLegacySha256(ADMIN_LOGIN_ID, ADMIN_DEFAULT_PASS)
        return constantTimeEquals(stored, defaultPbkdf2) || constantTimeEquals(stored, defaultLegacy)
    }

    private fun refreshDefaultAdminPasswordFlag() {
        _isDefaultAdminPasswordActive.value = computeIsUsingDefaultAdminPassword()
    }

    fun init(context: Context) {
        if (initialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        loadFromPrefs()
        refreshDefaultAdminPasswordFlag()
        cloudSync = runCatching { FirestoreSyncEngine(context.applicationContext) }.getOrNull()
        initialized = true
    }

    fun attachFirestoreSession(uid: String, email: String?, displayName: String?) {
        val engine = cloudSync ?: return
        val defaultAdminHash = passwordHashes[ADMIN_LOGIN_ID]
            ?: hashPassword(ADMIN_LOGIN_ID, ADMIN_DEFAULT_PASS)
        val defaultAdminCredKey = accountCredentialKeys[ADMIN_LOGIN_ID]
            ?: deriveCredentialKey(ADMIN_LOGIN_ID, defaultAdminHash)

        syncErrorCollectorJob?.cancel()
        syncErrorCollectorJob = repoScope.launch {
            engine.lastSyncError.collect { err ->
                _lastSyncError.value = err
            }
        }

        engine.attachSession(
            uid = uid,
            email = email,
            displayName = displayName,
            defaultAdminHash = defaultAdminHash,
            defaultAdminCredentialKey = defaultAdminCredKey,
            deriveCredentialKeyFn = ::deriveCredentialKey,
            onUsersSynced = { cloudUsers, cloudHashes, cloudCredKeys ->
                val merged = cloudUsers.toMutableList()
                if (merged.none { it.loginId.equals(ADMIN_LOGIN_ID, ignoreCase = true) }) {
                    merged.add(0, defaultAdminUser)
                }
                _users.value = merged
                cloudHashes.forEach { (k, v) -> passwordHashes[k] = v }
                cloudCredKeys.forEach { (k, v) -> accountCredentialKeys[k] = v }
                if (!passwordHashes.containsKey(ADMIN_LOGIN_ID)) {
                    val admHash = hashPassword(ADMIN_LOGIN_ID, ADMIN_DEFAULT_PASS)
                    passwordHashes[ADMIN_LOGIN_ID] = admHash
                    accountCredentialKeys[ADMIN_LOGIN_ID] = deriveCredentialKey(ADMIN_LOGIN_ID, admHash)
                }
                refreshDefaultAdminPasswordFlag()
                persistState()
            },
            onStudentsSynced = { fullList ->
                fullStudentProfiles.clear()
                fullList.forEach { fullStudentProfiles[it.studentId] = it }
                _students.value = fullList
                persistState()
            },
            onRosterSynced = { rosterList ->
                val mergedById = LinkedHashMap<String, Student>()
                rosterList.forEach { r ->
                    val pii = fullStudentProfiles[r.studentId]
                    mergedById[r.studentId] = if (pii != null) {
                        pii.copy(
                            admissionNumber = r.admissionNumber.ifBlank { pii.admissionNumber },
                            name = r.name.ifBlank { pii.name },
                            rollNumber = r.rollNumber.ifBlank { pii.rollNumber },
                            className = r.className.ifBlank { pii.className },
                            section = r.section.ifBlank { pii.section },
                            loginId = r.loginId.ifBlank { pii.loginId },
                            status = r.status
                        )
                    } else {
                        r
                    }
                }
                fullStudentProfiles.forEach { (id, fullStu) ->
                    if (!mergedById.containsKey(id)) {
                        mergedById[id] = fullStu
                    }
                }
                _students.value = mergedById.values.toList()
                persistState()
            },
            onTeachersSynced = { list ->
                _teachers.value = list
                persistState()
            },
            onHomeworkSynced = { list ->
                _homework.value = list
                persistState()
            },
            onDiarySynced = { list ->
                _diaryEntries.value = list
                persistState()
            },
            onExamsSynced = { list ->
                _exams.value = list
                persistState()
            },
            onAttendanceSynced = { list ->
                _attendance.value = list
                persistState()
            },
            onFeesSynced = { list ->
                _fees.value = list
                persistState()
            },
            onNoticesSynced = { list ->
                if (list.isNotEmpty()) {
                    _notices.value = list
                    persistState()
                }
            },
            onLeavesSynced = { list ->
                _leaveRequests.value = list
                persistState()
            },
            onTeacherLeavesSynced = { list ->
                _teacherLeaveRequests.value = list
                persistState()
            },
            onAuditLogsSynced = { list ->
                if (list.isNotEmpty()) {
                    _auditLogs.value = list
                    persistState()
                }
            }
        )
        _cloudConnected.value = engine.cloudConnected.value
        _lastSyncError.value = engine.lastSyncError.value

        val activeUser = _currentUser.value
        if (activeUser != null) {
            val studentObj = if (activeUser.role == UserRole.STUDENT || activeUser.role == UserRole.PARENT) {
                _students.value.find {
                    it.studentId == activeUser.linkedStudentId || it.loginId.equals(activeUser.loginId, ignoreCase = true)
                }
            } else null
            val teacherObj = if (activeUser.role == UserRole.TEACHER) {
                _teachers.value.find { it.loginId.equals(activeUser.loginId, ignoreCase = true) }
            } else null
            val linkedEntityId = when (activeUser.role) {
                UserRole.STUDENT, UserRole.PARENT -> activeUser.linkedStudentId ?: studentObj?.studentId
                UserRole.TEACHER -> teacherObj?.teacherId ?: activeUser.linkedStudentId
                UserRole.SUPER_ADMIN -> null
            }
            val classKey = when (activeUser.role) {
                UserRole.STUDENT, UserRole.PARENT -> studentObj?.let { normalizeClassKey(it.className, it.section) }
                UserRole.TEACHER -> teacherObj?.classTeacherOf?.let { normalizeCombinedClass(it) }
                UserRole.SUPER_ADMIN -> null
            }
            engine.scopeListenersForRole(activeUser.role, linkedEntityId, classKey)
        }
    }

    suspend fun retryActiveUserProfileSync() {
        val activeUser = _currentUser.value ?: return
        val engine = cloudSync ?: return
        if (!engine.cloudConnected.value) return
        if (activeUser.role == UserRole.STUDENT || activeUser.role == UserRole.PARENT) {
            val linkedId = activeUser.linkedStudentId ?: return
            val loaded = engine.fetchSingleStudentProfile(linkedId)
            if (loaded != null) {
                fullStudentProfiles.clear()
                fullStudentProfiles[loaded.studentId] = loaded
                _students.value = listOf(loaded)
                persistState()
                val cKey = normalizeClassKey(loaded.className, loaded.section)
                engine.observeSingleStudentProfile(linkedId) { updatedStu ->
                    fullStudentProfiles[updatedStu.studentId] = updatedStu
                    _students.value = listOf(updatedStu)
                    persistState()
                }
                engine.scopeListenersForRole(activeUser.role, linkedId, cKey)
            }
        }
    }

    fun detachFirestoreSession(clearSchoolUser: Boolean = false) {
        syncErrorCollectorJob?.cancel()
        syncErrorCollectorJob = null
        cloudSync?.detachListeners()
        _cloudConnected.value = false
        fullStudentProfiles.clear()
        if (clearSchoolUser) {
            _currentUser.value = null
        }
    }

    private fun isAdminSession(): Boolean = _currentUser.value?.role == UserRole.SUPER_ADMIN

    private fun isStaffSession(): Boolean {
        val role = _currentUser.value?.role
        return role == UserRole.SUPER_ADMIN || role == UserRole.TEACHER
    }

    internal fun reloadFromPrefsForTesting(context: Context? = null) {
        prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        syncErrorCollectorJob?.cancel()
        syncErrorCollectorJob = null
        cloudSync = null
        fullStudentProfiles.clear()
        _cloudConnected.value = false
        _lastSyncError.value = null
        _currentUser.value = null
        _users.value = listOf(defaultAdminUser)
        _students.value = emptyList()
        _teachers.value = emptyList()
        _homework.value = emptyList()
        _diaryEntries.value = emptyList()
        _exams.value = emptyList()
        _attendance.value = emptyList()
        _fees.value = emptyList()
        _leaveRequests.value = emptyList()
        _teacherLeaveRequests.value = emptyList()
        passwordHashes.clear()
        accountCredentialKeys.clear()
        val admHash = hashPassword(ADMIN_LOGIN_ID, ADMIN_DEFAULT_PASS)
        passwordHashes[ADMIN_LOGIN_ID] = admHash
        accountCredentialKeys[ADMIN_LOGIN_ID] = deriveCredentialKey(ADMIN_LOGIN_ID, admHash)
        failedAttempts.clear()
        lockoutTime.clear()
        initialized = context != null
        if (context != null) {
            loadFromPrefs()
        }
        refreshDefaultAdminPasswordFlag()
    }

    /**
     * Pure-Kotlin RFC 2898 PBKDF2-HMAC-SHA256 (10,000 iterations, 32-byte key -> 64 hex chars).
     * Uses javax.crypto.Mac("HmacSHA256") for full Android API 24+ compatibility.
     */
    internal fun hashPassword(loginId: String, rawPassword: String): String {
        val cleanId = loginId.trim().replace(" ", "").uppercase()
        val rawBytes = rawPassword.trim().toByteArray(Charsets.UTF_8)
        val keyBytes = if (rawBytes.isEmpty()) ByteArray(1) else rawBytes
        val saltBytes = "IPS_PATNA_18_PBKDF2_V2::$cleanId".toByteArray(Charsets.UTF_8)

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))

        val saltAndBlock = ByteArray(saltBytes.size + 4)
        System.arraycopy(saltBytes, 0, saltAndBlock, 0, saltBytes.size)
        saltAndBlock[saltBytes.size + 3] = 1

        var u = mac.doFinal(saltAndBlock)
        val derived = u.copyOf()
        for (i in 1 until PBKDF2_ITERATIONS) {
            u = mac.doFinal(u)
            for (j in derived.indices) {
                derived[j] = (derived[j].toInt() xor u[j].toInt()).toByte()
            }
        }
        return derived.joinToString("") { "%02x".format(it) }
    }

    private fun hashPasswordLegacySha256(loginId: String, rawPassword: String): String {
        val input = "IPS_PATNA_18::${loginId.trim().uppercase()}::${rawPassword.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    internal fun deriveCredentialKey(loginId: String, passwordHash: String): String {
        val cleanId = loginId.trim().replace(" ", "").uppercase()
        val input = "IPS_CRED_KEY_V2::$cleanId::$passwordHash"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun normalizeClassKey(className: String, section: String): String {
        val cleanClass = className.trim()
            .replace(Regex("^class\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("th$|st$|nd$|rd$", RegexOption.IGNORE_CASE), "")
            .uppercase()
            .let {
                when (it) {
                    "X" -> "10"
                    "IX" -> "9"
                    "VIII" -> "8"
                    "VII" -> "7"
                    "VI" -> "6"
                    "V" -> "5"
                    "IV" -> "4"
                    "III" -> "3"
                    "II" -> "2"
                    "I" -> "1"
                    else -> it
                }
            }
        val cleanSection = section.trim().uppercase()
        return "$cleanClass-$cleanSection"
    }

    private fun normalizeCombinedClass(classSection: String): String {
        val parts = classSection.split("-", " ")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("Class", ignoreCase = true) }
        return if (parts.size >= 2) {
            normalizeClassKey(parts[0], parts[1])
        } else if (parts.size == 1) {
            normalizeClassKey(parts[0], "A")
        } else {
            classSection.trim().uppercase()
        }
    }

    fun getClassTeacherFor(className: String, section: String, teachersList: List<Teacher> = _teachers.value): Teacher? {
        val targetKey = normalizeClassKey(className, section)
        val exactClassTeacher = teachersList.find { teacher ->
            teacher.classTeacherOf != null && normalizeCombinedClass(teacher.classTeacherOf) == targetKey
        }
        if (exactClassTeacher != null) return exactClassTeacher

        val sameClassOnly = targetKey.substringBefore("-")
        val classMatch = teachersList.find { teacher ->
            teacher.classTeacherOf != null &&
                normalizeCombinedClass(teacher.classTeacherOf).substringBefore("-") == sameClassOnly
        }
        if (classMatch != null) return classMatch

        return teachersList.find { teacher ->
            teacher.assignedClasses.any { normalizeCombinedClass(it) == targetKey }
        }
    }

    fun matchesClassAndSection(
        recordClass: String,
        recordSection: String,
        targetClassSection: String
    ): Boolean {
        return normalizeClassKey(recordClass, recordSection) == normalizeCombinedClass(targetClassSection)
    }

    fun todayDate(): String {
        return SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date())
    }

    fun suggestStudentLoginId(): String {
        var idx = _students.value.size + 1
        while (true) {
            val candidate = "STU${idx.toString().padStart(3, '0')}"
            if (_users.value.none { it.loginId.equals(candidate, ignoreCase = true) }) return candidate
            idx++
        }
    }

    fun suggestTeacherLoginId(): String {
        var idx = _teachers.value.size + 1
        while (true) {
            val candidate = "TCH${idx.toString().padStart(3, '0')}"
            if (_users.value.none { it.loginId.equals(candidate, ignoreCase = true) }) return candidate
            idx++
        }
    }

    fun suggestParentLoginId(): String {
        var idx = _users.value.count { it.role == UserRole.PARENT } + 1
        while (true) {
            val candidate = "PAR${idx.toString().padStart(3, '0')}"
            if (_users.value.none { it.loginId.equals(candidate, ignoreCase = true) }) return candidate
            idx++
        }
    }

    fun suggestPassword(): String = "IPS@${(1000..9999).random()}"

    private fun checkLockout(upperId: String): LoginResult.Locked? {
        val now = System.currentTimeMillis()
        val lockExpiry = lockoutTime[upperId] ?: 0L
        if (now < lockExpiry) {
            val remainingMins = ((lockExpiry - now) / 60000L) + 1L
            return LoginResult.Locked("Account locked due to multiple failed attempts. Try again in $remainingMins minutes.")
        }
        if (lockExpiry > 0L) {
            lockoutTime.remove(upperId)
            failedAttempts.remove(upperId)
            persistState()
        }
        return null
    }

    private fun recordFailedLogin(upperId: String): LoginResult {
        val attempts = (failedAttempts[upperId] ?: 0) + 1
        failedAttempts[upperId] = attempts
        if (attempts >= 5) {
            lockoutTime[upperId] = System.currentTimeMillis() + (15 * 60 * 1000L)
            persistState()
            addAuditLog("ACCOUNT_LOCKED", "Security System", upperId, "Locked out after 5 failed login attempts.")
            return LoginResult.Locked("Too many failed attempts. Account locked for 15 minutes.")
        }
        persistState()
        val remaining = 5 - attempts
        return LoginResult.Error("Invalid Login ID or Password. $remaining attempts remaining.")
    }

    private fun accountStatusError(status: AccountStatus): LoginResult.Error? {
        return when (status) {
            AccountStatus.ACTIVE -> null
            AccountStatus.INACTIVE -> LoginResult.Error("Account is inactive. Contact School Admin.")
            AccountStatus.BLOCKED -> LoginResult.Error("Account is blocked. Contact School Admin.")
            AccountStatus.SUSPENDED -> LoginResult.Error("Account is suspended. Contact School Admin.")
            AccountStatus.PERMANENTLY_DISABLED -> LoginResult.Error("Account is permanently disabled.")
        }
    }

    fun login(loginId: String, pass: String): LoginResult {
        val upperId = loginId.trim().replace(" ", "").uppercase()
        val cleanPass = pass.trim()
        if (upperId.isBlank() || cleanPass.isBlank()) {
            return LoginResult.Error("Please enter both Login ID and Password.")
        }
        if (!LOGIN_ID_REGEX.matches(upperId)) {
            return LoginResult.Error("Invalid Login ID format. Use only letters, numbers, '-' or '_' (3-32 characters).")
        }

        checkLockout(upperId)?.let { return it }

        val user = _users.value.find { it.loginId.trim().replace(" ", "").equals(upperId, ignoreCase = true) }
            ?: return recordFailedLogin(upperId)

        accountStatusError(user.status)?.let { return it }

        val canonicalId = user.loginId.trim().replace(" ", "").uppercase()
        val storedHash = passwordHashes[canonicalId]
            ?: passwordHashes[user.loginId.trim().uppercase()]
            ?: passwordHashes.entries.find { it.key.trim().replace(" ", "").equals(canonicalId, ignoreCase = true) }?.value
        val pbkdf2Hash = hashPassword(canonicalId, cleanPass)
        val legacyCanonical = hashPasswordLegacySha256(canonicalId, cleanPass)
        val legacyRaw = hashPasswordLegacySha256(user.loginId, cleanPass)

        val valid = storedHash != null && (
            constantTimeEquals(storedHash, pbkdf2Hash) ||
                constantTimeEquals(storedHash, legacyCanonical) ||
                constantTimeEquals(storedHash, legacyRaw)
            )
        if (!valid) {
            return recordFailedLogin(upperId)
        }

        failedAttempts.remove(upperId)
        lockoutTime.remove(upperId)
        persistState()
        _currentUser.value = user
        addAuditLog("USER_LOGIN", user.name, canonicalId, "Successful login as ${user.role}")
        return LoginResult.Success(user)
    }

    suspend fun loginWithCloudSync(loginId: String, pass: String): LoginResult {
        val upperId = loginId.trim().replace(" ", "").uppercase()
        val cleanPass = pass.trim()
        if (upperId.isBlank() || cleanPass.isBlank()) {
            return LoginResult.Error("Please enter both Login ID and Password.")
        }
        if (!LOGIN_ID_REGEX.matches(upperId)) {
            return LoginResult.Error("Invalid Login ID format. Use only letters, numbers, '-' or '_' (3-32 characters).")
        }

        checkLockout(upperId)?.let { return it }

        val engine = cloudSync
        val isCloudReady = engine != null && engine.cloudConnected.value
        if (isCloudReady && engine != null) {
            // Two-factor Admin protection: ADM001 can ONLY log in from the authorized Admin Google account
            if (upperId == ADMIN_LOGIN_ID && !engine.isAuthorizedAdmin()) {
                return LoginResult.Error("Admin login is only permitted from the authorized School Admin Google account.")
            }

            val pbkdf2Hash = hashPassword(upperId, cleanPass)
            val pbkdf2CredKey = deriveCredentialKey(upperId, pbkdf2Hash)
            val legacyHash = hashPasswordLegacySha256(upperId, cleanPass)
            val legacyCredKey = deriveCredentialKey(upperId, legacyHash)

            val pbkdf2Fetch = engine.fetchSchoolCredential(pbkdf2CredKey)
            if (pbkdf2Fetch.isFailure) {
                return LoginResult.Error("Could not reach school server. Please check internet connection and try again.")
            }

            var matchedCred = pbkdf2Fetch.getOrNull()
            var matchedHash = pbkdf2Hash

            if (matchedCred == null) {
                val legacyFetch = engine.fetchSchoolCredential(legacyCredKey)
                if (legacyFetch.isFailure) {
                    return LoginResult.Error("Could not reach school server. Please check internet connection and try again.")
                }
                matchedCred = legacyFetch.getOrNull()
                if (matchedCred != null) {
                    matchedHash = legacyHash
                }
            }

            if (matchedCred != null && matchedCred.loginId.trim().replace(" ", "").equals(upperId, ignoreCase = true)) {
                if (matchedCred.role == UserRole.SUPER_ADMIN && !engine.isAuthorizedAdmin()) {
                    return LoginResult.Error("Admin login is only permitted from the authorized School Admin Google account.")
                }
                accountStatusError(matchedCred.status)?.let { return it }

                val canonicalId = matchedCred.loginId.trim().replace(" ", "").uppercase()
                val syncedUser = User(
                    uid = "u_$canonicalId",
                    loginId = canonicalId,
                    name = matchedCred.name.ifBlank { canonicalId },
                    role = matchedCred.role,
                    status = matchedCred.status,
                    linkedStudentId = matchedCred.linkedEntityId
                )

                val memberRes = engine.upsertSchoolMember(
                    loginId = canonicalId,
                    role = matchedCred.role,
                    credentialKey = matchedCred.credentialKey,
                    linkedEntityId = matchedCred.linkedEntityId,
                    classKey = matchedCred.classKey
                )
                if (memberRes.isFailure) {
                    return LoginResult.Error("Server session verification failed. Please check internet or contact School Admin.")
                }

                // Clear any previous user's cached academic data on shared devices for Student/Parent
                if (syncedUser.role == UserRole.STUDENT || syncedUser.role == UserRole.PARENT) {
                    clearRoleScopedDataInMemory()
                }

                val updatedUsers = _users.value.filterNot {
                    it.loginId.trim().replace(" ", "").equals(canonicalId, ignoreCase = true)
                } + syncedUser
                _users.value = updatedUsers
                passwordHashes[canonicalId] = matchedHash
                accountCredentialKeys[canonicalId] = matchedCred.credentialKey
                failedAttempts.remove(upperId)
                lockoutTime.remove(upperId)
                refreshDefaultAdminPasswordFlag()
                _currentUser.value = syncedUser
                persistState()

                var resolvedClassKey = matchedCred.classKey
                val linkedEntityId = matchedCred.linkedEntityId

                if ((syncedUser.role == UserRole.STUDENT || syncedUser.role == UserRole.PARENT) && !linkedEntityId.isNullOrBlank()) {
                    val loadedStu = engine.fetchSingleStudentProfile(linkedEntityId)
                    if (loadedStu != null) {
                        fullStudentProfiles.clear()
                        fullStudentProfiles[loadedStu.studentId] = loadedStu
                        _students.value = listOf(loadedStu)
                        persistState()
                        val loadedClassKey = normalizeClassKey(loadedStu.className, loadedStu.section)
                        if (resolvedClassKey.isNullOrBlank()) {
                            resolvedClassKey = loadedClassKey
                        }
                    }
                    engine.observeSingleStudentProfile(linkedEntityId) { updatedStu ->
                        fullStudentProfiles[updatedStu.studentId] = updatedStu
                        _students.value = listOf(updatedStu)
                        persistState()
                    }
                }

                engine.scopeListenersForRole(
                    role = syncedUser.role,
                    linkedStudentId = linkedEntityId,
                    classKey = resolvedClassKey
                )
                addAuditLog("USER_LOGIN", syncedUser.name, canonicalId, "Successful verified login as ${syncedUser.role}")
                return LoginResult.Success(syncedUser)
            }

            // First-time Admin bootstrap fallback: only if this IS the verified Admin Google account
            if (upperId == ADMIN_LOGIN_ID && engine.isAuthorizedAdmin()) {
                val localAdminResult = login(upperId, cleanPass)
                if (localAdminResult is LoginResult.Success) {
                    val admHash = passwordHashes[ADMIN_LOGIN_ID] ?: pbkdf2Hash
                    val admCredKey = accountCredentialKeys[ADMIN_LOGIN_ID] ?: deriveCredentialKey(ADMIN_LOGIN_ID, admHash)
                    engine.upsertSchoolMember(
                        loginId = ADMIN_LOGIN_ID,
                        role = UserRole.SUPER_ADMIN,
                        credentialKey = admCredKey,
                        linkedEntityId = null,
                        classKey = null
                    )
                    engine.scopeListenersForRole(UserRole.SUPER_ADMIN, null, null)
                }
                return localAdminResult
            }

            // Cloud is connected and credential was NOT found or was revoked — never trust stale local cache
            return recordFailedLogin(upperId)
        }

        // Offline / local unit-test mode
        return login(upperId, cleanPass)
    }

    private fun clearRoleScopedDataInMemory() {
        fullStudentProfiles.clear()
        _students.value = emptyList()
        _attendance.value = emptyList()
        _fees.value = emptyList()
        _homework.value = emptyList()
        _exams.value = emptyList()
        _diaryEntries.value = emptyList()
        _leaveRequests.value = emptyList()
        _teacherLeaveRequests.value = emptyList()
    }

    fun logout() {
        val u = _currentUser.value
        if (u != null) {
            addAuditLog("USER_LOGOUT", u.name, u.loginId, "User logged out.")
        }
        _currentUser.value = null
        if (cloudSync != null && _cloudConnected.value) {
            cloudSync?.clearScopedListeners()
            cloudSync?.clearSchoolMemberSession()
            clearRoleScopedDataInMemory()
            persistState()
        }
    }

    fun createStudentAccount(
        adminName: String,
        customLoginId: String,
        customPassword: String,
        admissionNo: String,
        name: String,
        className: String,
        section: String,
        fatherName: String,
        motherName: String,
        mobile: String,
        address: String
    ): Pair<Boolean, String> {
        if (!isAdminSession()) {
            return Pair(false, "Only School Admin can create student accounts.")
        }
        val cleanLoginId = customLoginId.trim().replace(" ", "").uppercase()
        val cleanPassword = customPassword.trim()
        val cleanName = name.trim()
        val cleanAdmNo = admissionNo.trim().ifBlank {
            var idx = _students.value.size + 1
            var candidate = "IPS-2026-${idx.toString().padStart(3, '0')}"
            while (_students.value.any { it.admissionNumber.equals(candidate, ignoreCase = true) }) {
                idx++
                candidate = "IPS-2026-${idx.toString().padStart(3, '0')}"
            }
            candidate
        }

        if (!LOGIN_ID_REGEX.matches(cleanLoginId)) {
            return Pair(false, "Login ID must be 3-32 characters using only letters, numbers, '-' or '_'.")
        }
        if (cleanPassword.length < 4) {
            return Pair(false, "Password must be at least 4 characters.")
        }
        if (cleanName.isBlank()) {
            return Pair(false, "Student Name is required.")
        }
        if (_users.value.any { it.loginId.equals(cleanLoginId, ignoreCase = true) }) {
            return Pair(false, "Login ID '$cleanLoginId' already exists. Please choose a unique Login ID.")
        }
        if (_students.value.any { it.admissionNumber.equals(cleanAdmNo, ignoreCase = true) }) {
            return Pair(false, "Admission Number '$cleanAdmNo' already exists.")
        }

        val studentId = nextId("s")
        val cleanClass = className.trim().ifBlank { "Class 10" }
        val cleanSection = section.trim().uppercase().ifBlank { "A" }

        val newStudent = Student(
            studentId = studentId,
            admissionNumber = cleanAdmNo,
            name = cleanName,
            rollNumber = (_students.value.count {
                matchesClassAndSection(it.className, it.section, "$cleanClass-$cleanSection")
            } + 1).toString().padStart(2, '0'),
            className = cleanClass,
            section = cleanSection,
            fatherName = fatherName.trim(),
            motherName = motherName.trim(),
            dob = "01-01-2011",
            gender = "Student",
            mobileNumber = mobile.trim(),
            address = address.trim().ifBlank { "Bataganj, Digha, Patna-18" },
            admissionDate = todayDate(),
            loginId = cleanLoginId,
            status = AccountStatus.ACTIVE
        )

        val newUser = User(
            uid = "u_$studentId",
            loginId = cleanLoginId,
            name = cleanName,
            role = UserRole.STUDENT,
            status = AccountStatus.ACTIVE,
            mustChangePassword = false,
            linkedStudentId = studentId
        )

        val pwdHash = hashPassword(cleanLoginId, cleanPassword)
        val credKey = deriveCredentialKey(cleanLoginId, pwdHash)
        fullStudentProfiles[newStudent.studentId] = newStudent
        _students.value = _students.value + newStudent
        _users.value = _users.value + newUser
        passwordHashes[cleanLoginId] = pwdHash
        accountCredentialKeys[cleanLoginId] = credKey
        failedAttempts.remove(cleanLoginId)
        lockoutTime.remove(cleanLoginId)
        persistState()
        cloudSync?.writeStudentAndAccount(
            student = newStudent,
            classKey = normalizeClassKey(cleanClass, cleanSection),
            passwordHash = pwdHash,
            credentialKey = credKey
        )

        addAuditLog("CREATE_STUDENT", adminName, cleanLoginId, "Created student $cleanName ($cleanClass-$cleanSection, Adm: $cleanAdmNo)")
        return Pair(true, "Student account created!\nLogin ID: $cleanLoginId\nPassword: $cleanPassword")
    }

    fun createTeacherAccount(
        adminName: String,
        customLoginId: String,
        customPassword: String,
        name: String,
        mobile: String,
        classTeacherOf: String,
        subjects: String
    ): Pair<Boolean, String> {
        if (!isAdminSession()) {
            return Pair(false, "Only School Admin can create teacher accounts.")
        }
        val cleanLoginId = customLoginId.trim().replace(" ", "").uppercase()
        val cleanPassword = customPassword.trim()
        val cleanName = name.trim()

        if (!LOGIN_ID_REGEX.matches(cleanLoginId)) {
            return Pair(false, "Teacher Login ID must be 3-32 characters using only letters, numbers, '-' or '_'.")
        }
        if (cleanPassword.length < 4) {
            return Pair(false, "Password must be at least 4 characters.")
        }
        if (cleanName.isBlank()) {
            return Pair(false, "Teacher Name is required.")
        }
        if (_users.value.any { it.loginId.equals(cleanLoginId, ignoreCase = true) }) {
            return Pair(false, "Login ID '$cleanLoginId' already exists. Please choose a unique Login ID.")
        }

        val teacherId = nextId("t")
        val cleanClass = classTeacherOf.trim()
        val subjectList = subjects.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("General") }

        val newTeacher = Teacher(
            teacherId = teacherId,
            name = cleanName,
            email = "${cleanName.lowercase().replace(Regex("\\s+"), ".")}@idealpublicschool.edu.in",
            mobileNumber = mobile.trim(),
            assignedClasses = if (cleanClass.isNotEmpty()) listOf(cleanClass) else emptyList(),
            assignedSubjects = subjectList,
            classTeacherOf = cleanClass.ifEmpty { null },
            loginId = cleanLoginId,
            status = AccountStatus.ACTIVE
        )

        val newUser = User(
            uid = "u_$teacherId",
            loginId = cleanLoginId,
            name = cleanName,
            role = UserRole.TEACHER,
            status = AccountStatus.ACTIVE,
            mustChangePassword = false
        )

        val clearedIds = mutableListOf<String>()
        val updatedTeachers = _teachers.value.map { existing ->
            if (cleanClass.isNotEmpty() && existing.classTeacherOf != null &&
                normalizeCombinedClass(existing.classTeacherOf) == normalizeCombinedClass(cleanClass)
            ) {
                clearedIds.add(existing.teacherId)
                existing.copy(classTeacherOf = null)
            } else existing
        } + newTeacher

        val pwdHash = hashPassword(cleanLoginId, cleanPassword)
        val credKey = deriveCredentialKey(cleanLoginId, pwdHash)
        val resolvedClassKey = cleanClass.takeIf { it.isNotEmpty() }?.let { normalizeCombinedClass(it) }
        _teachers.value = updatedTeachers
        _users.value = _users.value + newUser
        passwordHashes[cleanLoginId] = pwdHash
        accountCredentialKeys[cleanLoginId] = credKey
        failedAttempts.remove(cleanLoginId)
        lockoutTime.remove(cleanLoginId)
        persistState()
        cloudSync?.writeTeacherAndAccount(
            teacher = newTeacher,
            classKey = resolvedClassKey,
            passwordHash = pwdHash,
            credentialKey = credKey,
            clearedTeacherIds = clearedIds
        )

        addAuditLog("CREATE_TEACHER", adminName, cleanLoginId, "Created teacher $cleanName (Class Teacher: ${cleanClass.ifEmpty { "None" }})")
        return Pair(true, "Teacher account created!\nLogin ID: $cleanLoginId\nPassword: $cleanPassword")
    }

    fun createParentAccount(
        adminName: String,
        studentId: String,
        parentName: String,
        customLoginId: String,
        customPassword: String
    ): Pair<Boolean, String> {
        if (!isAdminSession()) {
            return Pair(false, "Only School Admin can create parent accounts.")
        }
        val cleanLoginId = customLoginId.trim().replace(" ", "").uppercase()
        val cleanPassword = customPassword.trim()
        val cleanName = parentName.trim()

        if (!LOGIN_ID_REGEX.matches(cleanLoginId)) {
            return Pair(false, "Parent Login ID must be 3-32 characters using only letters, numbers, '-' or '_'.")
        }
        if (cleanPassword.length < 4) {
            return Pair(false, "Password must be at least 4 characters.")
        }
        if (cleanName.isBlank()) {
            return Pair(false, "Parent Name is required.")
        }
        if (_users.value.any { it.loginId.equals(cleanLoginId, ignoreCase = true) }) {
            return Pair(false, "Login ID '$cleanLoginId' already exists.")
        }

        val linkedStudent = _students.value.find { it.studentId == studentId }
        val resolvedClassKey = linkedStudent?.let { normalizeClassKey(it.className, it.section) }

        val newUser = User(
            uid = nextId("u_par"),
            loginId = cleanLoginId,
            name = cleanName,
            role = UserRole.PARENT,
            status = AccountStatus.ACTIVE,
            linkedStudentId = studentId
        )

        val pwdHash = hashPassword(cleanLoginId, cleanPassword)
        val credKey = deriveCredentialKey(cleanLoginId, pwdHash)
        _users.value = _users.value + newUser
        passwordHashes[cleanLoginId] = pwdHash
        accountCredentialKeys[cleanLoginId] = credKey
        failedAttempts.remove(cleanLoginId)
        lockoutTime.remove(cleanLoginId)
        persistState()
        cloudSync?.writeParentAccount(
            loginId = cleanLoginId,
            parentName = cleanName,
            linkedStudentId = studentId,
            classKey = resolvedClassKey,
            passwordHash = pwdHash,
            credentialKey = credKey
        )

        addAuditLog("CREATE_PARENT", adminName, cleanLoginId, "Created parent account for $cleanName linked to student $studentId")
        return Pair(true, "Parent account created!\nLogin ID: $cleanLoginId\nPassword: $cleanPassword")
    }

    fun assignClassTeacher(adminName: String, teacherId: String, classSection: String) {
        if (!isAdminSession()) return
        val cleanClass = classSection.trim()
        if (cleanClass.isEmpty()) return
        val targetNorm = normalizeCombinedClass(cleanClass)
        val clearedIds = mutableListOf<String>()
        var updatedAssignedClasses = listOf(cleanClass)
        var targetTeacherLoginId: String? = null
        _teachers.value = _teachers.value.map { teacher ->
            when {
                teacher.teacherId == teacherId -> {
                    targetTeacherLoginId = teacher.loginId.trim().replace(" ", "").uppercase()
                    updatedAssignedClasses = (teacher.assignedClasses + cleanClass).distinct()
                    teacher.copy(classTeacherOf = cleanClass, assignedClasses = updatedAssignedClasses)
                }
                teacher.classTeacherOf != null && normalizeCombinedClass(teacher.classTeacherOf) == targetNorm -> {
                    clearedIds.add(teacher.teacherId)
                    teacher.copy(classTeacherOf = null)
                }
                else -> teacher
            }
        }
        val targetCredKey = targetTeacherLoginId?.let { lid ->
            accountCredentialKeys[lid] ?: passwordHashes[lid]?.let { deriveCredentialKey(lid, it) }
        }
        persistState()
        cloudSync?.updateTeacherClassAssignment(
            teacherId = teacherId,
            teacherLoginId = targetTeacherLoginId,
            credentialKey = targetCredKey,
            classSection = cleanClass,
            classKey = targetNorm,
            assignedClasses = updatedAssignedClasses,
            clearedTeacherIds = clearedIds
        )
        val tName = _teachers.value.find { it.teacherId == teacherId }?.name ?: teacherId
        addAuditLog("ASSIGN_CLASS_TEACHER", adminName, tName, "Assigned as Class Teacher of $cleanClass")
    }

    fun updateAccountStatus(adminName: String, loginId: String, newStatus: AccountStatus) {
        if (!isAdminSession()) return
        val cleanId = loginId.trim().replace(" ", "").uppercase()
        val matchedStuId = _students.value.find { it.loginId.equals(cleanId, ignoreCase = true) }?.studentId
        val matchedTchId = _teachers.value.find { it.loginId.equals(cleanId, ignoreCase = true) }?.teacherId
        val credKey = accountCredentialKeys[cleanId] ?: passwordHashes[cleanId]?.let { deriveCredentialKey(cleanId, it) }
        _users.value = _users.value.map { user ->
            if (user.loginId.equals(cleanId, ignoreCase = true)) user.copy(status = newStatus) else user
        }
        _students.value = _students.value.map { student ->
            if (student.loginId.equals(cleanId, ignoreCase = true)) student.copy(status = newStatus) else student
        }
        _teachers.value = _teachers.value.map { teacher ->
            if (teacher.loginId.equals(cleanId, ignoreCase = true)) teacher.copy(status = newStatus) else teacher
        }
        persistState()
        cloudSync?.updateAccountStatus(cleanId, newStatus, credKey, matchedStuId, matchedTchId)
        addAuditLog("UPDATE_STATUS", adminName, cleanId, "Changed account status to $newStatus")
    }

    private fun resolveAccountMetadata(cleanId: String): Triple<User?, String?, String?> {
        val user = _users.value.find { it.loginId.trim().replace(" ", "").equals(cleanId, ignoreCase = true) }
        val stu = _students.value.find {
            it.loginId.equals(cleanId, ignoreCase = true) ||
                (user?.linkedStudentId != null && it.studentId == user.linkedStudentId)
        }
        val tch = _teachers.value.find { it.loginId.equals(cleanId, ignoreCase = true) }
        val linkedId = when (user?.role) {
            UserRole.STUDENT, UserRole.PARENT -> user.linkedStudentId ?: stu?.studentId
            UserRole.TEACHER -> tch?.teacherId ?: user.linkedStudentId
            else -> null
        }
        val classKey = when (user?.role) {
            UserRole.STUDENT, UserRole.PARENT -> stu?.let { normalizeClassKey(it.className, it.section) }
            UserRole.TEACHER -> tch?.classTeacherOf?.let { normalizeCombinedClass(it) }
            else -> null
        }
        return Triple(user, linkedId, classKey)
    }

    fun resetPassword(adminName: String, loginId: String, customNewPassword: String): Pair<Boolean, String> {
        if (_currentUser.value?.role != UserRole.SUPER_ADMIN) {
            return Pair(false, "Only School Admin can change or reset passwords.")
        }
        val cleanId = loginId.trim().replace(" ", "").uppercase()
        val cleanPass = customNewPassword.trim()
        if (cleanPass.length < 4) {
            return Pair(false, "New password must be at least 4 characters.")
        }
        val oldCredKey = accountCredentialKeys[cleanId] ?: passwordHashes[cleanId]?.let { deriveCredentialKey(cleanId, it) }
        val newHash = hashPassword(cleanId, cleanPass)
        val newCredKey = deriveCredentialKey(cleanId, newHash)
        val (user, linkedId, classKey) = resolveAccountMetadata(cleanId)

        passwordHashes[cleanId] = newHash
        accountCredentialKeys[cleanId] = newCredKey
        failedAttempts.remove(cleanId)
        lockoutTime.remove(cleanId)
        refreshDefaultAdminPasswordFlag()
        persistState()
        cloudSync?.updateAccountPasswordHash(
            loginId = cleanId,
            newHash = newHash,
            newCredentialKey = newCredKey,
            oldCredentialKey = oldCredKey,
            accountName = user?.name ?: cleanId,
            role = user?.role ?: UserRole.STUDENT,
            status = user?.status ?: AccountStatus.ACTIVE,
            linkedEntityId = linkedId,
            classKey = classKey
        )
        addAuditLog("RESET_PASSWORD", adminName, cleanId, "Admin updated password for $cleanId")
        return Pair(true, "Password updated!\nLogin ID: $cleanId\nNew Password: $cleanPass")
    }

    fun changeAdminPassword(currentPassword: String, newPassword: String): Pair<Boolean, String> {
        val activeUser = _currentUser.value
        if (activeUser == null || activeUser.role != UserRole.SUPER_ADMIN) {
            return Pair(false, "Only Super Admin can change the Admin password.")
        }
        val cleanCurrent = currentPassword.trim()
        val cleanNew = newPassword.trim()
        if (cleanCurrent.isBlank()) {
            return Pair(false, "Please enter your current password.")
        }
        val storedHash = passwordHashes[ADMIN_LOGIN_ID]
        val currentPbkdf2 = hashPassword(ADMIN_LOGIN_ID, cleanCurrent)
        val currentLegacy = hashPasswordLegacySha256(ADMIN_LOGIN_ID, cleanCurrent)
        val currentMatches = storedHash != null && (
            constantTimeEquals(storedHash, currentPbkdf2) ||
                constantTimeEquals(storedHash, currentLegacy)
            )
        if (!currentMatches) {
            return Pair(false, "Current Admin password is incorrect.")
        }
        if (cleanNew.length < 4) {
            return Pair(false, "New password must be at least 4 characters.")
        }
        if (cleanNew == cleanCurrent) {
            return Pair(false, "New password must be different from current password.")
        }
        val oldCredKey = accountCredentialKeys[ADMIN_LOGIN_ID]
            ?: storedHash?.let { deriveCredentialKey(ADMIN_LOGIN_ID, it) }
        val newHash = hashPassword(ADMIN_LOGIN_ID, cleanNew)
        val newCredKey = deriveCredentialKey(ADMIN_LOGIN_ID, newHash)
        passwordHashes[ADMIN_LOGIN_ID] = newHash
        accountCredentialKeys[ADMIN_LOGIN_ID] = newCredKey
        failedAttempts.remove(ADMIN_LOGIN_ID)
        lockoutTime.remove(ADMIN_LOGIN_ID)
        refreshDefaultAdminPasswordFlag()
        persistState()
        cloudSync?.updateAccountPasswordHash(
            loginId = ADMIN_LOGIN_ID,
            newHash = newHash,
            newCredentialKey = newCredKey,
            oldCredentialKey = oldCredKey,
            accountName = activeUser.name,
            role = UserRole.SUPER_ADMIN,
            status = AccountStatus.ACTIVE,
            linkedEntityId = null,
            classKey = null
        )
        addAuditLog("CHANGE_ADMIN_PASSWORD", activeUser.name, ADMIN_LOGIN_ID, "Super Admin changed their own password.")
        return Pair(true, "Admin password updated!\nLogin ID: $ADMIN_LOGIN_ID\nNew Password: $cleanNew")
    }

    fun deleteAccount(adminName: String, loginId: String): Pair<Boolean, String> {
        if (!isAdminSession()) return Pair(false, "Only School Admin can delete accounts.")
        val cleanId = loginId.trim().replace(" ", "").uppercase()
        if (cleanId == ADMIN_LOGIN_ID) return Pair(false, "Cannot delete Super Admin account.")
        val matchedStuId = _students.value.find { it.loginId.equals(cleanId, ignoreCase = true) }?.studentId
        val matchedTchId = _teachers.value.find { it.loginId.equals(cleanId, ignoreCase = true) }?.teacherId
        val credKey = accountCredentialKeys.remove(cleanId)
            ?: passwordHashes[cleanId]?.let { deriveCredentialKey(cleanId, it) }
        _users.value = _users.value.filterNot { it.loginId.equals(cleanId, ignoreCase = true) }
        _students.value = _students.value.filterNot { it.loginId.equals(cleanId, ignoreCase = true) }
        _teachers.value = _teachers.value.filterNot { it.loginId.equals(cleanId, ignoreCase = true) }
        if (matchedStuId != null) fullStudentProfiles.remove(matchedStuId)
        passwordHashes.remove(cleanId)
        failedAttempts.remove(cleanId)
        lockoutTime.remove(cleanId)
        persistState()
        cloudSync?.deleteAccountDocs(cleanId, credKey, matchedStuId, matchedTchId)
        addAuditLog("DELETE_ACCOUNT", adminName, cleanId, "Deleted account $cleanId")
        return Pair(true, "Account $cleanId deleted permanently.")
    }

    fun submitLeaveRequest(
        studentId: String,
        studentName: String,
        className: String,
        section: String,
        fromDate: String,
        toDate: String,
        reason: String
    ): Boolean {
        val activeUser = _currentUser.value ?: return false
        if (activeUser.role == UserRole.STUDENT || activeUser.role == UserRole.PARENT) {
            val ownStudentId = activeUser.linkedStudentId ?: _students.value.find {
                it.loginId.equals(activeUser.loginId, ignoreCase = true)
            }?.studentId
            if (ownStudentId.isNullOrBlank() || studentId != ownStudentId) {
                return false
            }
        }
        val cleanReason = reason.trim()
        if (cleanReason.isBlank()) return false
        val newLeave = LeaveRequest(
            leaveId = nextId("leave"),
            studentId = studentId,
            studentName = studentName,
            className = className,
            section = section,
            fromDate = fromDate,
            toDate = toDate,
            reason = cleanReason,
            status = "PENDING"
        )
        _leaveRequests.value = listOf(newLeave) + _leaveRequests.value
        persistState()
        cloudSync?.writeLeaveRequest(newLeave, normalizeClassKey(className, section))
        val teacherName = getClassTeacherFor(className, section)?.name ?: "Class Teacher"
        addAuditLog("SUBMIT_LEAVE", studentName, teacherName, "Leave request ($className-$section) from $fromDate to $toDate.")
        return true
    }

    fun updateLeaveStatus(leaveId: String, newStatus: String, performedBy: String) {
        if (!isStaffSession()) return
        if (newStatus !in setOf("APPROVED", "REJECTED")) return
        val existing = _leaveRequests.value.find { it.leaveId == leaveId } ?: return
        // Match server-side terminal-state rule: non-Admin Teachers can only decide PENDING leaves
        if (!isAdminSession() && existing.status != "PENDING") return
        _leaveRequests.value = _leaveRequests.value.map { leave ->
            if (leave.leaveId == leaveId) leave.copy(status = newStatus, reviewedBy = performedBy) else leave
        }
        persistState()
        cloudSync?.updateLeaveStatus(leaveId, newStatus, performedBy)
        addAuditLog("UPDATE_LEAVE", performedBy, leaveId, "Leave request marked as $newStatus")
    }

    fun submitTeacherLeaveRequest(
        teacherId: String,
        teacherName: String,
        teacherLoginId: String,
        classTeacherOf: String,
        fromDate: String,
        toDate: String,
        reason: String
    ): Pair<Boolean, String> {
        if (!isStaffSession()) {
            return Pair(false, "Only Teachers can submit teacher leave applications.")
        }
        val cleanReason = reason.trim()
        val cleanFrom = fromDate.trim().ifBlank { todayDate() }
        val cleanTo = toDate.trim().ifBlank { cleanFrom }
        if (cleanReason.isBlank()) {
            return Pair(false, "Please enter a reason for leave.")
        }
        val newLeave = TeacherLeaveRequest(
            leaveId = nextId("tleave"),
            teacherId = teacherId.ifBlank { "t_$teacherLoginId" },
            teacherName = teacherName.trim().ifBlank { "Teacher" },
            teacherLoginId = teacherLoginId.trim().uppercase(),
            classTeacherOf = classTeacherOf.trim(),
            fromDate = cleanFrom,
            toDate = cleanTo,
            reason = cleanReason,
            status = "PENDING"
        )
        _teacherLeaveRequests.value = listOf(newLeave) + _teacherLeaveRequests.value
        persistState()
        cloudSync?.writeTeacherLeaveRequest(newLeave)
        addAuditLog("TEACHER_LEAVE_APPLY", newLeave.teacherName, "Super Admin", "Teacher leave request ($cleanFrom to $cleanTo): $cleanReason")
        return Pair(true, "Leave application sent to School Admin for approval.")
    }

    fun updateTeacherLeaveStatus(leaveId: String, newStatus: String, performedBy: String): Boolean {
        if (_currentUser.value?.role != UserRole.SUPER_ADMIN) return false
        if (newStatus !in setOf("APPROVED", "REJECTED")) return false
        _teacherLeaveRequests.value = _teacherLeaveRequests.value.map { leave ->
            if (leave.leaveId == leaveId) leave.copy(status = newStatus, reviewedBy = performedBy) else leave
        }
        persistState()
        cloudSync?.updateTeacherLeaveStatus(leaveId, newStatus, performedBy)
        addAuditLog("UPDATE_TEACHER_LEAVE", performedBy, leaveId, "Teacher leave marked as $newStatus")
        return true
    }

    fun saveDailyAttendance(
        teacherName: String,
        classSection: String,
        statusMap: Map<String, String>
    ) {
        if (!isStaffSession()) return
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val updated = _attendance.value.toMutableList()
        val toSync = mutableListOf<Pair<AttendanceRecord, String>>()
        statusMap.forEach { (studentId, status) ->
            val stu = _students.value.find { it.studentId == studentId } ?: return@forEach
            updated.removeAll { it.studentId == studentId && it.date == dateStr }
            val rec = AttendanceRecord(
                recordId = "att_${stu.studentId}_$dateStr",
                studentId = stu.studentId,
                studentName = stu.name,
                className = stu.className,
                section = stu.section,
                date = dateStr,
                status = status
            )
            updated.add(0, rec)
            toSync.add(rec to normalizeClassKey(stu.className, stu.section))
        }
        _attendance.value = updated
        persistState()
        cloudSync?.writeAttendanceRecords(toSync, teacherName)
        addAuditLog("MARK_ATTENDANCE", teacherName, classSection, "Saved daily attendance for ${statusMap.size} students.")
    }

    fun addHomework(
        teacherName: String,
        className: String,
        section: String,
        subject: String,
        title: String,
        description: String,
        submissionDate: String,
        photoBase64: String = ""
    ): Boolean {
        if (!isStaffSession()) return false
        val hw = Homework(
            homeworkId = nextId("hw"),
            className = className,
            section = section,
            subject = subject.ifBlank { "General" },
            title = title,
            description = description,
            assignedDate = todayDate(),
            submissionDate = submissionDate.ifBlank { todayDate() },
            teacherName = teacherName,
            photoBase64 = photoBase64.trim()
        )
        _homework.value = listOf(hw) + _homework.value
        persistState()
        cloudSync?.writeHomework(hw, normalizeClassKey(className, section))
        addAuditLog("ADD_HOMEWORK", teacherName, "$className-$section", "Assigned homework: $title")
        return true
    }

    fun addDiaryEntry(
        teacherName: String,
        className: String,
        section: String,
        studentId: String,
        studentName: String,
        title: String,
        message: String,
        photoBase64: String = ""
    ): Pair<Boolean, String> {
        if (!isStaffSession()) {
            return Pair(false, "Only Teachers or Admin can send diary notes.")
        }
        val cleanTitle = title.trim()
        val cleanMessage = message.trim()
        if (cleanTitle.isBlank() || cleanMessage.isBlank()) {
            return Pair(false, "Please enter both diary title and note message.")
        }
        val entry = DiaryEntry(
            diaryId = nextId("diary"),
            className = className.trim().ifBlank { "Class 10" },
            section = section.trim().uppercase().ifBlank { "A" },
            studentId = studentId.trim(),
            studentName = studentName.trim().ifBlank { "All Students" },
            title = cleanTitle,
            message = cleanMessage,
            date = todayDate(),
            teacherName = teacherName.trim().ifBlank { "Teacher" },
            photoBase64 = photoBase64.trim()
        )
        _diaryEntries.value = listOf(entry) + _diaryEntries.value
        persistState()
        cloudSync?.writeDiaryEntry(entry, normalizeClassKey(entry.className, entry.section))
        addAuditLog("ADD_DIARY", entry.teacherName, "${entry.className}-${entry.section}", "Sent diary to ${entry.studentName}: ${entry.title}")
        return Pair(true, "Diary sent to ${entry.studentName} (${entry.className}-${entry.section}).")
    }

    fun calculateGrade(obtainedMarks: Int, maxMarks: Int): String {
        if (maxMarks <= 0) return "N/A"
        val pct = (obtainedMarks * 100.0) / maxMarks
        return when {
            pct >= 90.0 -> "A+"
            pct >= 80.0 -> "A"
            pct >= 70.0 -> "B+"
            pct >= 60.0 -> "B"
            pct >= 50.0 -> "C"
            pct >= 33.0 -> "D"
            else -> "F"
        }
    }

    fun addExamResult(
        teacherName: String,
        student: Student,
        examName: String,
        subject: String,
        maxMarks: Int,
        obtainedMarks: Int,
        remarks: String = "",
        photoBase64: String = ""
    ): Pair<Boolean, String> {
        if (!isStaffSession()) {
            return Pair(false, "Only Teachers or Admin can publish exam results.")
        }
        val cleanExam = examName.trim()
        val cleanSubject = subject.trim()
        if (cleanExam.isBlank() || cleanSubject.isBlank()) {
            return Pair(false, "Please enter both Exam Name and Subject.")
        }
        if (maxMarks !in 1..1000) {
            return Pair(false, "Max marks must be between 1 and 1000.")
        }
        if (obtainedMarks < 0 || obtainedMarks > maxMarks) {
            return Pair(false, "Obtained marks must be between 0 and $maxMarks.")
        }
        val grade = calculateGrade(obtainedMarks, maxMarks)
        val result = ExamResult(
            resultId = nextId("res"),
            studentId = student.studentId,
            studentName = student.name,
            examName = cleanExam,
            className = student.className,
            subject = cleanSubject,
            maxMarks = maxMarks,
            obtainedMarks = obtainedMarks,
            grade = grade,
            section = student.section,
            remarks = remarks.trim(),
            teacherName = teacherName.trim().ifBlank { "Teacher" },
            photoBase64 = photoBase64.trim()
        )
        _exams.value = listOf(result) + _exams.value
        persistState()
        cloudSync?.writeExamResult(result, normalizeClassKey(student.className, student.section))
        addAuditLog("PUBLISH_RESULT", result.teacherName, student.loginId, "Published $cleanExam ($cleanSubject): $obtainedMarks/$maxMarks ($grade)")
        return Pair(true, "Result sent to ${student.name}: $obtainedMarks/$maxMarks ($grade).")
    }

    fun addNotice(author: String, title: String, content: String, audience: String = "ALL"): Boolean {
        if (!isAdminSession()) return false
        val notice = Notice(
            noticeId = nextId("n"),
            title = title,
            content = content,
            targetAudience = audience,
            date = todayDate(),
            author = author
        )
        _notices.value = listOf(notice) + _notices.value
        persistState()
        cloudSync?.writeNotice(notice)
        addAuditLog("PUBLISH_NOTICE", author, audience, "Published notice: $title")
        return true
    }

    fun addFeeRecord(
        adminName: String,
        student: Student,
        feeType: String,
        amount: Double,
        dueDate: String,
        photoBase64: String = ""
    ): Boolean {
        if (!isAdminSession()) return false
        val cleanType = feeType.trim()
        if (cleanType.isBlank() || amount < 1.0 || amount > 1_000_000.0 || amount.isNaN()) return false
        val record = FeeRecord(
            feeId = nextId("fee"),
            studentId = student.studentId,
            studentName = student.name,
            className = "${student.className}-${student.section}",
            feeType = cleanType,
            totalAmount = amount,
            paidAmount = 0.0,
            dueDate = dueDate.trim(),
            status = "PENDING",
            photoBase64 = photoBase64.trim()
        )
        _fees.value = listOf(record) + _fees.value
        persistState()
        cloudSync?.writeFeeRecord(record)
        addAuditLog("ADD_FEE", adminName, student.loginId, "Added fee $cleanType (₹${amount.toInt()}) for ${student.name}")
        return true
    }

    fun updateFeeStatus(adminName: String, feeId: String, markPaid: Boolean) {
        if (!isAdminSession()) return
        var updatedPaid = 0.0
        var updatedStatus = if (markPaid) "PAID" else "PENDING"
        _fees.value = _fees.value.map { fee ->
            if (fee.feeId == feeId) {
                updatedPaid = if (markPaid) fee.totalAmount else 0.0
                updatedStatus = if (markPaid) "PAID" else "PENDING"
                fee.copy(
                    status = updatedStatus,
                    paidAmount = updatedPaid
                )
            } else fee
        }
        persistState()
        cloudSync?.updateFeePayment(feeId, updatedPaid, updatedStatus)
        addAuditLog("UPDATE_FEE", adminName, feeId, "Marked fee as $updatedStatus")
    }

    fun addAuditLog(action: String, performedBy: String, targetUser: String, details: String) {
        val log = AuditLog(
            logId = nextId("log"),
            action = action,
            performedBy = performedBy,
            targetUser = targetUser,
            details = details,
            timestamp = System.currentTimeMillis()
        )
        _auditLogs.value = (listOf(log) + _auditLogs.value).take(100)
        persistState()
        cloudSync?.writeAuditLog(log)
    }

    // --- Local Persistence (SharedPreferences + JSON) ---

    private fun persistState() {
        val sp = prefs ?: return
        val editor = sp.edit()

        // Users
        val usersArr = JSONArray()
        _users.value.forEach { u ->
            usersArr.put(JSONObject().apply {
                put("uid", u.uid)
                put("loginId", u.loginId)
                put("name", u.name)
                put("role", u.role.name)
                put("status", u.status.name)
                put("linkedStudentId", u.linkedStudentId ?: "")
                put("createdAt", u.createdAt)
            })
        }
        editor.putString(KEY_USERS, usersArr.toString())

        // Password hashes
        val passObj = JSONObject()
        passwordHashes.forEach { (k, v) -> passObj.put(k, v) }
        editor.putString(KEY_PASSWORDS, passObj.toString())

        // Cryptographic credential keys
        val credObj = JSONObject()
        accountCredentialKeys.forEach { (k, v) -> credObj.put(k, v) }
        editor.putString(KEY_CRED_KEYS, credObj.toString())

        // Persisted login brute-force lockouts
        val lockObj = JSONObject()
        val allLockedIds = (failedAttempts.keys + lockoutTime.keys)
        allLockedIds.forEach { id ->
            val entry = JSONObject().apply {
                put("attempts", failedAttempts[id] ?: 0)
                put("until", lockoutTime[id] ?: 0L)
            }
            lockObj.put(id, entry)
        }
        editor.putString(KEY_LOCKOUTS, lockObj.toString())

        // Students
        val stuArr = JSONArray()
        _students.value.forEach { s ->
            stuArr.put(JSONObject().apply {
                put("studentId", s.studentId)
                put("admissionNumber", s.admissionNumber)
                put("name", s.name)
                put("rollNumber", s.rollNumber)
                put("className", s.className)
                put("section", s.section)
                put("fatherName", s.fatherName)
                put("motherName", s.motherName)
                put("dob", s.dob)
                put("gender", s.gender)
                put("mobileNumber", s.mobileNumber)
                put("address", s.address)
                put("admissionDate", s.admissionDate)
                put("loginId", s.loginId)
                put("status", s.status.name)
            })
        }
        editor.putString(KEY_STUDENTS, stuArr.toString())

        // Teachers
        val tchArr = JSONArray()
        _teachers.value.forEach { t ->
            tchArr.put(JSONObject().apply {
                put("teacherId", t.teacherId)
                put("name", t.name)
                put("email", t.email)
                put("mobileNumber", t.mobileNumber)
                put("assignedClasses", JSONArray(t.assignedClasses))
                put("assignedSubjects", JSONArray(t.assignedSubjects))
                put("classTeacherOf", t.classTeacherOf ?: "")
                put("loginId", t.loginId)
                put("status", t.status.name)
            })
        }
        editor.putString(KEY_TEACHERS, tchArr.toString())

        // Attendance
        val attArr = JSONArray()
        _attendance.value.forEach { a ->
            attArr.put(JSONObject().apply {
                put("recordId", a.recordId)
                put("studentId", a.studentId)
                put("studentName", a.studentName)
                put("className", a.className)
                put("section", a.section)
                put("date", a.date)
                put("status", a.status)
            })
        }
        editor.putString(KEY_ATTENDANCE, attArr.toString())

        // Fees
        val feeArr = JSONArray()
        _fees.value.forEach { f ->
            feeArr.put(JSONObject().apply {
                put("feeId", f.feeId)
                put("studentId", f.studentId)
                put("studentName", f.studentName)
                put("className", f.className)
                put("feeType", f.feeType)
                put("totalAmount", f.totalAmount)
                put("paidAmount", f.paidAmount)
                put("dueDate", f.dueDate)
                put("status", f.status)
                put("photoBase64", f.photoBase64)
            })
        }
        editor.putString(KEY_FEES, feeArr.toString())

        // Homework
        val hwArr = JSONArray()
        _homework.value.forEach { h ->
            hwArr.put(JSONObject().apply {
                put("homeworkId", h.homeworkId)
                put("className", h.className)
                put("section", h.section)
                put("subject", h.subject)
                put("title", h.title)
                put("description", h.description)
                put("assignedDate", h.assignedDate)
                put("submissionDate", h.submissionDate)
                put("teacherName", h.teacherName)
                put("photoBase64", h.photoBase64)
            })
        }
        editor.putString(KEY_HOMEWORK, hwArr.toString())

        // Exams
        val exArr = JSONArray()
        _exams.value.forEach { e ->
            exArr.put(JSONObject().apply {
                put("resultId", e.resultId)
                put("studentId", e.studentId)
                put("studentName", e.studentName)
                put("examName", e.examName)
                put("className", e.className)
                put("section", e.section)
                put("subject", e.subject)
                put("maxMarks", e.maxMarks)
                put("obtainedMarks", e.obtainedMarks)
                put("grade", e.grade)
                put("remarks", e.remarks)
                put("teacherName", e.teacherName)
                put("photoBase64", e.photoBase64)
            })
        }
        editor.putString(KEY_EXAMS, exArr.toString())

        // Notices
        val nArr = JSONArray()
        _notices.value.forEach { n ->
            nArr.put(JSONObject().apply {
                put("noticeId", n.noticeId)
                put("title", n.title)
                put("content", n.content)
                put("targetAudience", n.targetAudience)
                put("date", n.date)
                put("author", n.author)
            })
        }
        editor.putString(KEY_NOTICES, nArr.toString())

        // Leaves
        val lvArr = JSONArray()
        _leaveRequests.value.forEach { l ->
            lvArr.put(JSONObject().apply {
                put("leaveId", l.leaveId)
                put("studentId", l.studentId)
                put("studentName", l.studentName)
                put("className", l.className)
                put("section", l.section)
                put("fromDate", l.fromDate)
                put("toDate", l.toDate)
                put("reason", l.reason)
                put("status", l.status)
                put("reviewedBy", l.reviewedBy)
            })
        }
        editor.putString(KEY_LEAVES, lvArr.toString())

        // Diary entries
        val diaryArr = JSONArray()
        _diaryEntries.value.forEach { d ->
            diaryArr.put(JSONObject().apply {
                put("diaryId", d.diaryId)
                put("className", d.className)
                put("section", d.section)
                put("studentId", d.studentId)
                put("studentName", d.studentName)
                put("title", d.title)
                put("message", d.message)
                put("date", d.date)
                put("teacherName", d.teacherName)
                put("photoBase64", d.photoBase64)
            })
        }
        editor.putString(KEY_DIARY, diaryArr.toString())

        // Teacher leaves
        val tLvArr = JSONArray()
        _teacherLeaveRequests.value.forEach { l ->
            tLvArr.put(JSONObject().apply {
                put("leaveId", l.leaveId)
                put("teacherId", l.teacherId)
                put("teacherName", l.teacherName)
                put("teacherLoginId", l.teacherLoginId)
                put("classTeacherOf", l.classTeacherOf)
                put("fromDate", l.fromDate)
                put("toDate", l.toDate)
                put("reason", l.reason)
                put("status", l.status)
                put("reviewedBy", l.reviewedBy)
            })
        }
        editor.putString(KEY_TEACHER_LEAVES, tLvArr.toString())

        // Audit logs
        val auArr = JSONArray()
        _auditLogs.value.forEach { l ->
            auArr.put(JSONObject().apply {
                put("logId", l.logId)
                put("action", l.action)
                put("performedBy", l.performedBy)
                put("targetUser", l.targetUser)
                put("details", l.details)
                put("timestamp", l.timestamp)
            })
        }
        editor.putString(KEY_AUDIT, auArr.toString())

        editor.commit()
    }

    private fun loadFromPrefs() {
        val sp = prefs ?: return
        runCatching {
            sp.getString(KEY_USERS, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<User>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        User(
                            uid = o.getString("uid"),
                            loginId = o.getString("loginId"),
                            name = o.getString("name"),
                            role = UserRole.valueOf(o.getString("role")),
                            status = AccountStatus.valueOf(o.getString("status")),
                            linkedStudentId = o.optString("linkedStudentId", "").ifBlank { null },
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
                if (list.none { it.loginId == ADMIN_LOGIN_ID }) {
                    list.add(0, defaultAdminUser)
                }
                _users.value = list
            }
        }

        runCatching {
            sp.getString(KEY_PASSWORDS, null)?.let { json ->
                val obj = JSONObject(json)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val cleanKey = k.trim().replace(" ", "").uppercase()
                    val hash = obj.getString(k)
                    passwordHashes[cleanKey] = hash
                    if (!accountCredentialKeys.containsKey(cleanKey)) {
                        accountCredentialKeys[cleanKey] = deriveCredentialKey(cleanKey, hash)
                    }
                }
                if (!passwordHashes.containsKey(ADMIN_LOGIN_ID)) {
                    val admHash = hashPassword(ADMIN_LOGIN_ID, ADMIN_DEFAULT_PASS)
                    passwordHashes[ADMIN_LOGIN_ID] = admHash
                    accountCredentialKeys[ADMIN_LOGIN_ID] = deriveCredentialKey(ADMIN_LOGIN_ID, admHash)
                }
            }
        }

        runCatching {
            sp.getString(KEY_CRED_KEYS, null)?.let { json ->
                val obj = JSONObject(json)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    accountCredentialKeys[k.trim().replace(" ", "").uppercase()] = obj.getString(k)
                }
            }
        }

        runCatching {
            sp.getString(KEY_LOCKOUTS, null)?.let { json ->
                val obj = JSONObject(json)
                val now = System.currentTimeMillis()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val entry = obj.optJSONObject(k) ?: continue
                    val until = entry.optLong("until", 0L)
                    val attempts = entry.optInt("attempts", 0)
                    if (until > now) {
                        lockoutTime[k] = until
                        failedAttempts[k] = attempts.coerceAtLeast(5)
                    } else if (until == 0L && attempts > 0) {
                        failedAttempts[k] = attempts
                    }
                }
            }
        }

        runCatching {
            sp.getString(KEY_STUDENTS, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<Student>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        Student(
                            studentId = o.getString("studentId"),
                            admissionNumber = o.getString("admissionNumber"),
                            name = o.getString("name"),
                            rollNumber = o.optString("rollNumber", "01"),
                            className = o.getString("className"),
                            section = o.getString("section"),
                            fatherName = o.optString("fatherName", ""),
                            motherName = o.optString("motherName", ""),
                            dob = o.optString("dob", ""),
                            gender = o.optString("gender", ""),
                            mobileNumber = o.optString("mobileNumber", ""),
                            address = o.optString("address", ""),
                            admissionDate = o.optString("admissionDate", ""),
                            loginId = o.getString("loginId"),
                            status = AccountStatus.valueOf(o.optString("status", AccountStatus.ACTIVE.name))
                        )
                    )
                }
                _students.value = list
            }
        }

        runCatching {
            sp.getString(KEY_TEACHERS, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<Teacher>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val clsArr = o.optJSONArray("assignedClasses") ?: JSONArray()
                    val classes = (0 until clsArr.length()).map { clsArr.getString(it) }
                    val subArr = o.optJSONArray("assignedSubjects") ?: JSONArray()
                    val subjects = (0 until subArr.length()).map { subArr.getString(it) }
                    list.add(
                        Teacher(
                            teacherId = o.getString("teacherId"),
                            name = o.getString("name"),
                            email = o.optString("email", ""),
                            mobileNumber = o.optString("mobileNumber", ""),
                            assignedClasses = classes,
                            assignedSubjects = subjects,
                            classTeacherOf = o.optString("classTeacherOf", "").ifBlank { null },
                            loginId = o.getString("loginId"),
                            status = AccountStatus.valueOf(o.optString("status", AccountStatus.ACTIVE.name))
                        )
                    )
                }
                _teachers.value = list
            }
        }

        runCatching {

            sp.getString(KEY_ATTENDANCE, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<AttendanceRecord>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        AttendanceRecord(
                            recordId = o.getString("recordId"),
                            studentId = o.getString("studentId"),
                            studentName = o.getString("studentName"),
                            className = o.getString("className"),
                            section = o.getString("section"),
                            date = o.getString("date"),
                            status = o.getString("status")
                        )
                    )
                }
                _attendance.value = list
            }

            sp.getString(KEY_FEES, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<FeeRecord>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        FeeRecord(
                            feeId = o.getString("feeId"),
                            studentId = o.getString("studentId"),
                            studentName = o.getString("studentName"),
                            className = o.getString("className"),
                            feeType = o.getString("feeType"),
                            totalAmount = o.getDouble("totalAmount"),
                            paidAmount = o.getDouble("paidAmount"),
                            dueDate = o.getString("dueDate"),
                            status = o.getString("status"),
                            photoBase64 = o.optString("photoBase64", "")
                        )
                    )
                }
                _fees.value = list
            }

            sp.getString(KEY_HOMEWORK, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<Homework>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        Homework(
                            homeworkId = o.getString("homeworkId"),
                            className = o.getString("className"),
                            section = o.getString("section"),
                            subject = o.getString("subject"),
                            title = o.getString("title"),
                            description = o.getString("description"),
                            assignedDate = o.getString("assignedDate"),
                            submissionDate = o.getString("submissionDate"),
                            teacherName = o.getString("teacherName"),
                            photoBase64 = o.optString("photoBase64", "")
                        )
                    )
                }
                _homework.value = list
            }

            sp.getString(KEY_EXAMS, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<ExamResult>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        ExamResult(
                            resultId = o.getString("resultId"),
                            studentId = o.getString("studentId"),
                            studentName = o.getString("studentName"),
                            examName = o.getString("examName"),
                            className = o.getString("className"),
                            subject = o.getString("subject"),
                            maxMarks = o.getInt("maxMarks"),
                            obtainedMarks = o.getInt("obtainedMarks"),
                            grade = o.getString("grade"),
                            section = o.optString("section", "A"),
                            remarks = o.optString("remarks", ""),
                            teacherName = o.optString("teacherName", ""),
                            photoBase64 = o.optString("photoBase64", "")
                        )
                    )
                }
                _exams.value = list
            }

            sp.getString(KEY_NOTICES, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<Notice>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        Notice(
                            noticeId = o.getString("noticeId"),
                            title = o.getString("title"),
                            content = o.getString("content"),
                            targetAudience = o.getString("targetAudience"),
                            date = o.getString("date"),
                            author = o.getString("author")
                        )
                    )
                }
                if (list.isNotEmpty()) _notices.value = list
            }

            sp.getString(KEY_LEAVES, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<LeaveRequest>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        LeaveRequest(
                            leaveId = o.getString("leaveId"),
                            studentId = o.getString("studentId"),
                            studentName = o.getString("studentName"),
                            className = o.getString("className"),
                            section = o.getString("section"),
                            fromDate = o.getString("fromDate"),
                            toDate = o.getString("toDate"),
                            reason = o.getString("reason"),
                            status = o.getString("status"),
                            reviewedBy = o.optString("reviewedBy", "")
                        )
                    )
                }
                _leaveRequests.value = list
            }

            sp.getString(KEY_DIARY, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<DiaryEntry>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        DiaryEntry(
                            diaryId = o.getString("diaryId"),
                            className = o.getString("className"),
                            section = o.optString("section", "A"),
                            studentId = o.optString("studentId", ""),
                            studentName = o.optString("studentName", "All Students"),
                            title = o.getString("title"),
                            message = o.getString("message"),
                            date = o.getString("date"),
                            teacherName = o.getString("teacherName"),
                            photoBase64 = o.optString("photoBase64", "")
                        )
                    )
                }
                _diaryEntries.value = list
            }

            sp.getString(KEY_TEACHER_LEAVES, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<TeacherLeaveRequest>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        TeacherLeaveRequest(
                            leaveId = o.getString("leaveId"),
                            teacherId = o.getString("teacherId"),
                            teacherName = o.getString("teacherName"),
                            teacherLoginId = o.getString("teacherLoginId"),
                            classTeacherOf = o.optString("classTeacherOf", ""),
                            fromDate = o.getString("fromDate"),
                            toDate = o.getString("toDate"),
                            reason = o.getString("reason"),
                            status = o.getString("status"),
                            reviewedBy = o.optString("reviewedBy", "")
                        )
                    )
                }
                _teacherLeaveRequests.value = list
            }

            sp.getString(KEY_AUDIT, null)?.let { json ->
                val arr = JSONArray(json)
                val list = mutableListOf<AuditLog>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(
                        AuditLog(
                            logId = o.getString("logId"),
                            action = o.getString("action"),
                            performedBy = o.getString("performedBy"),
                            targetUser = o.getString("targetUser"),
                            details = o.getString("details"),
                            timestamp = o.getLong("timestamp")
                        )
                    )
                }
                if (list.isNotEmpty()) _auditLogs.value = list
            }
        }
    }
}

sealed class LoginResult {
    data class Success(val user: User) : LoginResult()
    data class Error(val message: String) : LoginResult()
    data class Locked(val message: String) : LoginResult()
}
