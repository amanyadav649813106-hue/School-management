package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class CloudSchoolCredential(
    val credentialKey: String,
    val loginId: String,
    val name: String,
    val role: UserRole,
    val status: AccountStatus,
    val linkedEntityId: String?,
    val classKey: String?
)

class FirestoreSyncEngine(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val SCHOOL_ID = "ideal_public_school_patna"
        const val BOOTSTRAP_ADMIN_EMAIL = "amanyadav649813106@gmail.com"
        private val HEX64_REGEX = Regex("^[a-fA-F0-9]{64}$")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val listeners = mutableListOf<ListenerRegistration>()
    private val scopedListeners = mutableListOf<ListenerRegistration>()
    private var studentProfileListener: ListenerRegistration? = null
    private var attachedUid: String? = null
    private var cachedCallbacks: SessionCallbacks? = null

    private val _cloudConnected = MutableStateFlow(false)
    val cloudConnected: StateFlow<Boolean> = _cloudConnected.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    fun clearLastSyncError() {
        _lastSyncError.value = null
    }

    private fun currentUid(): String? = try {
        Firebase.auth.currentUser?.uid
    } catch (_: Exception) {
        null
    }

    private fun requireUserId(): String {
        return currentUid()
            ?: throw IllegalStateException("User must be signed in before accessing Firestore.")
    }

    fun isBootstrappedAdmin(): Boolean {
        val u = try { Firebase.auth.currentUser } catch (_: Exception) { null } ?: return false
        return u.email.equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true) && u.isEmailVerified
    }

    suspend fun isAuthorizedAdmin(): Boolean {
        if (isBootstrappedAdmin()) return true
        val uid = currentUid() ?: return false
        return try {
            db.collection("admins").document(uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private data class SessionCallbacks(
        val uid: String,
        val onRosterSynced: (List<Student>) -> Unit,
        val onTeachersSynced: (List<Teacher>) -> Unit,
        val onNoticesSynced: (List<Notice>) -> Unit,
        val onHomeworkSynced: (List<Homework>) -> Unit,
        val onDiarySynced: (List<DiaryEntry>) -> Unit,
        val onExamsSynced: (List<ExamResult>) -> Unit,
        val onAttendanceSynced: (List<AttendanceRecord>) -> Unit,
        val onFeesSynced: (List<FeeRecord>) -> Unit,
        val onLeavesSynced: (List<LeaveRequest>) -> Unit,
        val onTeacherLeavesSynced: (List<TeacherLeaveRequest>) -> Unit
    )

    private fun parseHomeworkDocs(docs: List<DocumentSnapshot>): List<Homework> {
        return docs.sortedByDescending {
            it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
        }.map { doc ->
            Homework(
                homeworkId = doc.id,
                className = doc.getString("className").orEmpty(),
                section = doc.getString("section") ?: "A",
                subject = doc.getString("subject").orEmpty(),
                title = doc.getString("title").orEmpty(),
                description = doc.getString("description").orEmpty(),
                assignedDate = doc.getString("assignedDate").orEmpty(),
                submissionDate = doc.getString("submissionDate").orEmpty(),
                teacherName = doc.getString("teacherName").orEmpty(),
                photoBase64 = doc.getString("photoBase64").orEmpty()
            )
        }
    }

    private fun parseDiaryDocs(docs: List<DocumentSnapshot>): List<DiaryEntry> {
        return docs.sortedByDescending {
            it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
        }.map { doc ->
            DiaryEntry(
                diaryId = doc.id,
                className = doc.getString("className").orEmpty(),
                section = doc.getString("section") ?: "A",
                studentId = doc.getString("studentId").orEmpty(),
                studentName = doc.getString("studentName") ?: "All Students",
                title = doc.getString("title").orEmpty(),
                message = doc.getString("message").orEmpty(),
                date = doc.getString("date").orEmpty(),
                teacherName = doc.getString("teacherName").orEmpty(),
                photoBase64 = doc.getString("photoBase64").orEmpty()
            )
        }
    }

    private fun parseExamDocs(docs: List<DocumentSnapshot>): List<ExamResult> {
        return docs.sortedByDescending {
            it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
        }.map { doc ->
            ExamResult(
                resultId = doc.id,
                studentId = doc.getString("studentId").orEmpty(),
                studentName = doc.getString("studentName").orEmpty(),
                examName = doc.getString("examName").orEmpty(),
                className = doc.getString("className").orEmpty(),
                subject = doc.getString("subject").orEmpty(),
                maxMarks = (doc.getLong("maxMarks") ?: 100L).toInt(),
                obtainedMarks = (doc.getLong("obtainedMarks") ?: 0L).toInt(),
                grade = doc.getString("grade") ?: "A",
                section = doc.getString("section") ?: "A",
                remarks = doc.getString("remarks").orEmpty(),
                teacherName = doc.getString("teacherName").orEmpty(),
                photoBase64 = doc.getString("photoBase64").orEmpty()
            )
        }
    }

    private fun parseFeeDocs(docs: List<DocumentSnapshot>): List<FeeRecord> {
        return docs.sortedByDescending {
            it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
        }.map { doc ->
            FeeRecord(
                feeId = doc.id,
                studentId = doc.getString("studentId").orEmpty(),
                studentName = doc.getString("studentName").orEmpty(),
                className = doc.getString("className").orEmpty(),
                feeType = doc.getString("feeType").orEmpty(),
                totalAmount = (doc.get("totalAmount") as? Number)?.toDouble() ?: 0.0,
                paidAmount = (doc.get("paidAmount") as? Number)?.toDouble() ?: 0.0,
                dueDate = doc.getString("dueDate").orEmpty(),
                status = doc.getString("status") ?: "PENDING",
                photoBase64 = doc.getString("photoBase64").orEmpty()
            )
        }
    }

    private fun parseTeacherDocs(docs: List<DocumentSnapshot>): List<Teacher> {
        return docs.map { doc ->
            val classes = (doc.get("assignedClasses") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            val subjects = (doc.get("assignedSubjects") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            Teacher(
                teacherId = doc.id,
                name = doc.getString("name").orEmpty(),
                email = "",
                mobileNumber = "",
                assignedClasses = classes,
                assignedSubjects = subjects,
                classTeacherOf = doc.getString("classTeacherOf")?.ifBlank { null },
                loginId = doc.getString("loginId").orEmpty(),
                status = parseAccountStatus(doc.getString("status"))
            )
        }
    }

    private fun parseNoticeDocs(docs: List<DocumentSnapshot>): List<Notice> {
        return docs.sortedByDescending {
            it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
        }.map { doc ->
            Notice(
                noticeId = doc.id,
                title = doc.getString("title").orEmpty(),
                content = doc.getString("content").orEmpty(),
                targetAudience = doc.getString("targetAudience") ?: "ALL",
                date = doc.getString("date").orEmpty(),
                author = doc.getString("author").orEmpty()
            )
        }
    }

    fun clearScopedListeners() {
        scopedListeners.forEach { it.remove() }
        scopedListeners.clear()
        studentProfileListener?.remove()
        studentProfileListener = null
    }

    fun clearSchoolMemberSession() {
        scope.launch {
            val uid = currentUid() ?: return@launch
            try {
                db.collection("school_members").document(uid).delete().await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ignore if already absent
            }
        }
    }

    fun scopeListenersForRole(role: UserRole, linkedStudentId: String?, classKey: String?) {
        val cb = cachedCallbacks ?: return
        val uid = currentUid() ?: return
        if (uid != cb.uid) return

        clearScopedListeners()

        fun addScoped(path: String, query: com.google.firebase.firestore.Query, onDocs: (List<DocumentSnapshot>) -> Unit) {
            val reg = query.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (currentUid() == uid) {
                        handleFirestoreError(error, OperationType.LIST, path)
                        _lastSyncError.value = error.localizedMessage ?: "Sync error on $path"
                    }
                    return@addSnapshotListener
                }
                if (snapshot != null) onDocs(snapshot.documents)
            }
            scopedListeners.add(reg)
        }

        // Verified school members & Admin can observe teacher directory & official notices
        addScoped("teachers", db.collection("teachers").whereEqualTo("schoolId", SCHOOL_ID)) { docs ->
            cb.onTeachersSynced(parseTeacherDocs(docs))
        }
        addScoped("notices", db.collection("notices").whereEqualTo("schoolId", SCHOOL_ID)) { docs ->
            cb.onNoticesSynced(parseNoticeDocs(docs))
        }

        if (role == UserRole.STUDENT || role == UserRole.PARENT) {
            val sid = linkedStudentId.orEmpty()
            val cKey = classKey.orEmpty()

            // Merge class-wide diary (studentId == "") and personal diary (studentId == sid)
            // using two server-enforced queries matching firestore.rules
            var classDiaryDocs = emptyList<DocumentSnapshot>()
            var personalDiaryDocs = emptyList<DocumentSnapshot>()
            fun emitMergedDiary() {
                val mergedById = LinkedHashMap<String, DocumentSnapshot>()
                (classDiaryDocs + personalDiaryDocs).forEach { mergedById[it.id] = it }
                cb.onDiarySynced(parseDiaryDocs(mergedById.values.toList()))
            }

            if (cKey.isNotBlank()) {
                addScoped(
                    "homework",
                    db.collection("homework").whereEqualTo("schoolId", SCHOOL_ID).whereEqualTo("classKey", cKey)
                ) { docs ->
                    cb.onHomeworkSynced(parseHomeworkDocs(docs))
                }
                addScoped(
                    "diary_entries_class",
                    db.collection("diary_entries")
                        .whereEqualTo("schoolId", SCHOOL_ID)
                        .whereEqualTo("classKey", cKey)
                        .whereEqualTo("studentId", "")
                ) { docs ->
                    classDiaryDocs = docs
                    emitMergedDiary()
                }
            }
            if (sid.isNotBlank()) {
                addScoped(
                    "diary_entries_personal",
                    db.collection("diary_entries")
                        .whereEqualTo("schoolId", SCHOOL_ID)
                        .whereEqualTo("studentId", sid)
                ) { docs ->
                    personalDiaryDocs = docs
                    emitMergedDiary()
                }
                addScoped(
                    "exam_results",
                    db.collection("exam_results").whereEqualTo("schoolId", SCHOOL_ID).whereEqualTo("studentId", sid)
                ) { docs ->
                    cb.onExamsSynced(parseExamDocs(docs))
                }
                addScoped(
                    "attendance",
                    db.collection("attendance").whereEqualTo("schoolId", SCHOOL_ID).whereEqualTo("studentId", sid)
                ) { docs ->
                    val list = docs.sortedByDescending {
                        it.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
                    }.map { doc ->
                        AttendanceRecord(
                            recordId = doc.id,
                            studentId = doc.getString("studentId").orEmpty(),
                            studentName = doc.getString("studentName").orEmpty(),
                            className = doc.getString("className").orEmpty(),
                            section = doc.getString("section") ?: "A",
                            date = doc.getString("date").orEmpty(),
                            status = doc.getString("status") ?: "PRESENT"
                        )
                    }
                    cb.onAttendanceSynced(list)
                }
                addScoped(
                    "fees",
                    db.collection("fees").whereEqualTo("schoolId", SCHOOL_ID).whereEqualTo("studentId", sid)
                ) { docs ->
                    cb.onFeesSynced(parseFeeDocs(docs))
                }
                addScoped(
                    "leave_requests",
                    db.collection("leave_requests").whereEqualTo("schoolId", SCHOOL_ID).whereEqualTo("studentId", sid)
                ) { docs ->
                    val list = docs.sortedByDescending {
                        it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
                    }.map { doc ->
                        LeaveRequest(
                            leaveId = doc.id,
                            studentId = doc.getString("studentId").orEmpty(),
                            studentName = doc.getString("studentName").orEmpty(),
                            className = doc.getString("className").orEmpty(),
                            section = doc.getString("section") ?: "A",
                            fromDate = doc.getString("fromDate").orEmpty(),
                            toDate = doc.getString("toDate").orEmpty(),
                            reason = doc.getString("reason").orEmpty(),
                            status = doc.getString("status") ?: "PENDING",
                            reviewedBy = doc.getString("reviewedBy").orEmpty()
                        )
                    }
                    cb.onLeavesSynced(list)
                }
            }
        } else {
            // Admin or Teacher: school-wide academic data
            addScoped("class_rosters", db.collection("class_rosters").whereEqualTo("schoolId", SCHOOL_ID)) { docs ->
                val list = docs.map { doc ->
                    Student(
                        studentId = doc.id,
                        admissionNumber = doc.getString("admissionNumber").orEmpty(),
                        name = doc.getString("name").orEmpty(),
                        rollNumber = doc.getString("rollNumber") ?: "01",
                        className = doc.getString("className").orEmpty(),
                        section = doc.getString("section") ?: "A",
                        fatherName = "", motherName = "", dob = "", gender = "", mobileNumber = "", address = "", admissionDate = "",
                        loginId = doc.getString("loginId").orEmpty(),
                        status = parseAccountStatus(doc.getString("status"))
                    )
                }
                cb.onRosterSynced(list)
            }
            addScoped("homework", db.collection("homework").whereEqualTo("schoolId", SCHOOL_ID)) { docs ->
                cb.onHomeworkSynced(parseHomeworkDocs(docs))
            }
            addScoped("diary_entries", db.collection("diary_entries").whereEqualTo("schoolId", SCHOOL_ID)) { docs ->
                cb.onDiarySynced(parseDiaryDocs(docs))
            }
            addScoped("exam_results", db.collection("exam_results").whereEqualTo("schoolId", SCHOOL_ID)) { docs ->
                cb.onExamsSynced(parseExamDocs(docs))
            }
            addScoped("attendance", db.collection("attendance").whereEqualTo("schoolId", SCHOOL_ID)) { docs ->
                val list = docs.sortedByDescending {
                    it.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
                }.map { doc ->
                    AttendanceRecord(
                        recordId = doc.id,
                        studentId = doc.getString("studentId").orEmpty(),
                        studentName = doc.getString("studentName").orEmpty(),
                        className = doc.getString("className").orEmpty(),
                        section = doc.getString("section") ?: "A",
                        date = doc.getString("date").orEmpty(),
                        status = doc.getString("status") ?: "PRESENT"
                    )
                }
                cb.onAttendanceSynced(list)
            }
            // Financial privacy: Only SUPER_ADMIN listens to school-wide fee records
            if (role == UserRole.SUPER_ADMIN) {
                addScoped("fees", db.collection("fees").whereEqualTo("schoolId", SCHOOL_ID)) { docs ->
                    cb.onFeesSynced(parseFeeDocs(docs))
                }
            }
            addScoped("leave_requests", db.collection("leave_requests").whereEqualTo("schoolId", SCHOOL_ID)) { docs ->
                val list = docs.sortedByDescending {
                    it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
                }.map { doc ->
                    LeaveRequest(
                        leaveId = doc.id,
                        studentId = doc.getString("studentId").orEmpty(),
                        studentName = doc.getString("studentName").orEmpty(),
                        className = doc.getString("className").orEmpty(),
                        section = doc.getString("section") ?: "A",
                        fromDate = doc.getString("fromDate").orEmpty(),
                        toDate = doc.getString("toDate").orEmpty(),
                        reason = doc.getString("reason").orEmpty(),
                        status = doc.getString("status") ?: "PENDING",
                        reviewedBy = doc.getString("reviewedBy").orEmpty()
                    )
                }
                cb.onLeavesSynced(list)
            }
            val tLeaveQuery = if (role == UserRole.SUPER_ADMIN) {
                db.collection("teacher_leaves")
            } else {
                db.collection("teacher_leaves").whereEqualTo("applicantUid", uid)
            }
            addScoped("teacher_leaves", tLeaveQuery) { docs ->
                val list = docs.sortedByDescending {
                    it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.seconds ?: 0L
                }.map { doc ->
                    TeacherLeaveRequest(
                        leaveId = doc.id,
                        teacherId = doc.getString("teacherId").orEmpty(),
                        teacherName = doc.getString("teacherName").orEmpty(),
                        teacherLoginId = doc.getString("teacherLoginId").orEmpty(),
                        classTeacherOf = doc.getString("classTeacherOf").orEmpty(),
                        fromDate = doc.getString("fromDate").orEmpty(),
                        toDate = doc.getString("toDate").orEmpty(),
                        reason = doc.getString("reason").orEmpty(),
                        status = doc.getString("status") ?: "PENDING",
                        reviewedBy = doc.getString("reviewedBy").orEmpty()
                    )
                }
                cb.onTeacherLeavesSynced(list)
            }
        }
    }

    fun attachSession(
        uid: String,
        email: String?,
        displayName: String?,
        defaultAdminHash: String,
        defaultAdminCredentialKey: String,
        deriveCredentialKeyFn: (String, String) -> String,
        onUsersSynced: (List<User>, Map<String, String>, Map<String, String>) -> Unit,
        onStudentsSynced: (List<Student>) -> Unit,
        onRosterSynced: (List<Student>) -> Unit,
        onTeachersSynced: (List<Teacher>) -> Unit,
        onHomeworkSynced: (List<Homework>) -> Unit,
        onDiarySynced: (List<DiaryEntry>) -> Unit,
        onExamsSynced: (List<ExamResult>) -> Unit,
        onAttendanceSynced: (List<AttendanceRecord>) -> Unit,
        onFeesSynced: (List<FeeRecord>) -> Unit,
        onNoticesSynced: (List<Notice>) -> Unit,
        onLeavesSynced: (List<LeaveRequest>) -> Unit,
        onTeacherLeavesSynced: (List<TeacherLeaveRequest>) -> Unit,
        onAuditLogsSynced: (List<AuditLog>) -> Unit
    ) {
        if (uid.isBlank() || currentUid() != uid) return
        if (attachedUid == uid && _cloudConnected.value) return
        detachListeners()
        attachedUid = uid
        _lastSyncError.value = null

        cachedCallbacks = SessionCallbacks(
            uid = uid,
            onRosterSynced = onRosterSynced,
            onTeachersSynced = onTeachersSynced,
            onNoticesSynced = onNoticesSynced,
            onHomeworkSynced = onHomeworkSynced,
            onDiarySynced = onDiarySynced,
            onExamsSynced = onExamsSynced,
            onAttendanceSynced = onAttendanceSynced,
            onFeesSynced = onFeesSynced,
            onLeavesSynced = onLeavesSynced,
            onTeacherLeavesSynced = onTeacherLeavesSynced
        )

        val adminSession = isBootstrappedAdmin()

        scope.launch {
            ensureUserProfileDoc(uid, email, displayName)
            if (adminSession) {
                ensureAdminBootstrapDocs(uid, email, defaultAdminHash, defaultAdminCredentialKey)
            }
        }

        // Admin-only collections + immediate full school sync for bootstrapped Admin
        if (adminSession) {
            scopeListenersForRole(UserRole.SUPER_ADMIN, null, null)
            addQueryListener("school_accounts", db.collection("school_accounts"), uid) { docs ->
                val users = mutableListOf<User>()
                val hashes = mutableMapOf<String, String>()
                val credKeys = mutableMapOf<String, String>()
                docs.forEach { doc ->
                    val loginId = doc.getString("loginId") ?: doc.id
                    val canonicalId = loginId.trim().replace(" ", "").uppercase()
                    val role = parseUserRole(doc.getString("role"))
                    val status = parseAccountStatus(doc.getString("status"))
                    val hash = doc.getString("passwordHash").orEmpty()
                    val linkedId = doc.getString("linkedEntityId")?.ifBlank { null }
                    val classKey = doc.getString("classKey")?.ifBlank { null }
                    val storedCredKey = doc.getString("credentialKey")?.ifBlank { null }
                    users.add(
                        User(
                            uid = "u_$canonicalId",
                            loginId = canonicalId,
                            name = doc.getString("name").orEmpty(),
                            role = role,
                            status = status,
                            linkedStudentId = linkedId
                        )
                    )
                    if (hash.length == 64) {
                        hashes[canonicalId] = hash
                        val resolvedKey = storedCredKey ?: deriveCredentialKeyFn(canonicalId, hash)
                        credKeys[canonicalId] = resolvedKey
                        // Seamlessly migrate legacy school_accounts lacking /school_credentials/{key}
                        if (storedCredKey == null) {
                            migrateLegacyAccountCredential(
                                uid = uid,
                                loginId = canonicalId,
                                name = doc.getString("name").orEmpty().ifBlank { canonicalId },
                                role = role,
                                status = status,
                                linkedEntityId = linkedId,
                                classKey = classKey,
                                credentialKey = resolvedKey
                            )
                        }
                    }
                }
                onUsersSynced(users, hashes, credKeys)
            }

            addQueryListener("students", db.collection("students"), uid) { docs ->
                val list = docs.map { doc -> parseFullStudentDoc(doc) }
                onStudentsSynced(list)
            }

            addQueryListener("audit_logs", db.collection("audit_logs"), uid) { docs ->
                val list = docs.sortedByDescending {
                    it.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L
                }.take(100).map { doc ->
                    AuditLog(
                        logId = doc.id,
                        action = doc.getString("action").orEmpty(),
                        performedBy = doc.getString("performedBy").orEmpty(),
                        targetUser = doc.getString("targetUser").orEmpty(),
                        details = doc.getString("details").orEmpty(),
                        timestamp = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                            ?: System.currentTimeMillis()
                    )
                }
                onAuditLogsSynced(list)
            }
        }

        _cloudConnected.value = true
    }

    private fun migrateLegacyAccountCredential(
        uid: String,
        loginId: String,
        name: String,
        role: UserRole,
        status: AccountStatus,
        linkedEntityId: String?,
        classKey: String?,
        credentialKey: String
    ) {
        scope.launch {
            try {
                val batch = db.batch()
                val credPayload = mapOf(
                    "loginId" to loginId,
                    "name" to name.take(120),
                    "role" to role.name,
                    "status" to status.name,
                    "linkedEntityId" to linkedEntityId?.ifBlank { null },
                    "classKey" to classKey?.ifBlank { null },
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(db.collection("school_credentials").document(credentialKey), credPayload)
                batch.update(
                    db.collection("school_accounts").document(loginId),
                    mapOf(
                        "credentialKey" to credentialKey,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "school_credentials/$credentialKey")
            }
        }
    }

    fun observeSingleStudentProfile(studentId: String, onStudentLoaded: (Student) -> Unit) {
        val uid = currentUid() ?: return
        if (studentId.isBlank()) return
        studentProfileListener?.remove()
        val path = "students/$studentId"
        studentProfileListener = db.collection("students").document(studentId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (currentUid() == uid) {
                        handleFirestoreError(error, OperationType.GET, path)
                    }
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    onStudentLoaded(parseFullStudentDoc(snapshot))
                }
            }
    }

    suspend fun fetchSingleStudentProfile(studentId: String): Student? {
        if (studentId.isBlank() || currentUid() == null) return null
        val path = "students/$studentId"
        return try {
            val snap = db.collection("students").document(studentId).get().await()
            if (snap.exists()) parseFullStudentDoc(snap) else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            null
        }
    }

    fun deleteAccountDocs(
        loginId: String,
        credentialKey: String?,
        studentId: String?,
        teacherId: String?
    ) {
        scope.launch {
            if (currentUid() == null) return@launch
            val path = "school_accounts/$loginId"
            try {
                val batch = db.batch()
                batch.delete(db.collection("school_accounts").document(loginId))
                if (!credentialKey.isNullOrBlank() && HEX64_REGEX.matches(credentialKey)) {
                    batch.delete(db.collection("school_credentials").document(credentialKey))
                }
                if (!studentId.isNullOrBlank()) {
                    batch.delete(db.collection("students").document(studentId))
                    batch.delete(db.collection("class_rosters").document(studentId))
                }
                if (!teacherId.isNullOrBlank()) {
                    batch.delete(db.collection("teachers").document(teacherId))
                }
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun detachListeners() {
        listeners.forEach { it.remove() }
        listeners.clear()
        clearScopedListeners()
        cachedCallbacks = null
        attachedUid = null
        _cloudConnected.value = false
    }

    private fun addQueryListener(
        path: String,
        query: com.google.firebase.firestore.Query,
        expectedUid: String,
        onDocs: (List<DocumentSnapshot>) -> Unit
    ) {
        val reg = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                if (currentUid() == expectedUid) {
                    handleFirestoreError(error, OperationType.LIST, path)
                    _lastSyncError.value = error.localizedMessage ?: "Sync error on $path"
                }
                return@addSnapshotListener
            }
            if (snapshot != null) {
                onDocs(snapshot.documents)
            }
        }
        listeners.add(reg)
    }

    private suspend fun ensureUserProfileDoc(uid: String, email: String?, displayName: String?) {
        val path = "users/$uid"
        try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to (displayName?.take(120)?.ifBlank { "School User" } ?: "School User"),
                    "email" to email?.take(200),
                    "activeRole" to "NONE",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to (displayName?.take(120)?.ifBlank { "School User" } ?: "School User"),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
        }
    }

    private suspend fun ensureAdminBootstrapDocs(
        uid: String,
        email: String?,
        defaultAdminHash: String,
        defaultAdminCredentialKey: String
    ) {
        try {
            val adminRef = db.collection("admins").document(uid)
            if (!adminRef.get().await().exists()) {
                val adminPayload = mapOf(
                    "userId" to uid,
                    "email" to email?.take(200),
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                adminRef.set(adminPayload).await()
            }
            val admAccRef = db.collection("school_accounts").document("ADM001")
            if (!admAccRef.get().await().exists()) {
                val batch = db.batch()
                val accPayload = mapOf(
                    "loginId" to "ADM001",
                    "name" to "Super Admin (Ideal Public School)",
                    "role" to UserRole.SUPER_ADMIN.name,
                    "status" to AccountStatus.ACTIVE.name,
                    "passwordHash" to defaultAdminHash,
                    "credentialKey" to defaultAdminCredentialKey,
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val credPayload = mapOf(
                    "loginId" to "ADM001",
                    "name" to "Super Admin (Ideal Public School)",
                    "role" to UserRole.SUPER_ADMIN.name,
                    "status" to AccountStatus.ACTIVE.name,
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(admAccRef, accPayload)
                batch.set(db.collection("school_credentials").document(defaultAdminCredentialKey), credPayload)
                batch.commit().await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "admins/$uid")
        }
    }

    suspend fun fetchSchoolCredential(credentialKey: String): Result<CloudSchoolCredential?> {
        if (!HEX64_REGEX.matches(credentialKey)) {
            return Result.success(null)
        }
        val path = "school_credentials/$credentialKey"
        return try {
            requireUserId()
            val doc = db.collection("school_credentials").document(credentialKey).get().await()
            if (!doc.exists()) {
                Result.success(null)
            } else {
                Result.success(
                    CloudSchoolCredential(
                        credentialKey = credentialKey,
                        loginId = doc.getString("loginId").orEmpty(),
                        name = doc.getString("name").orEmpty(),
                        role = parseUserRole(doc.getString("role")),
                        status = parseAccountStatus(doc.getString("status")),
                        linkedEntityId = doc.getString("linkedEntityId")?.ifBlank { null },
                        classKey = doc.getString("classKey")?.ifBlank { null }
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun upsertSchoolMember(
        loginId: String,
        role: UserRole,
        credentialKey: String?,
        linkedEntityId: String?,
        classKey: String?
    ): Result<Unit> {
        var path = "school_members"
        return try {
            val uid = requireUserId()
            path = "school_members/$uid"
            val docRef = db.collection("school_members").document(uid)
            val snap = docRef.get().await()
            val validCredKey = credentialKey?.takeIf { HEX64_REGEX.matches(it) }
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "loginId" to loginId,
                    "role" to role.name,
                    "credentialKey" to validCredKey,
                    "linkedEntityId" to linkedEntityId?.ifBlank { null },
                    "classKey" to classKey?.ifBlank { null },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                val updateMap = mutableMapOf<String, Any?>(
                    "loginId" to loginId,
                    "role" to role.name,
                    "credentialKey" to validCredKey,
                    "linkedEntityId" to linkedEntityId?.ifBlank { null },
                    "classKey" to classKey?.ifBlank { null },
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updateMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun writeStudentAndAccount(
        student: Student,
        classKey: String,
        passwordHash: String,
        credentialKey: String
    ) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            try {
                val batch = db.batch()
                val accPayload = mapOf(
                    "loginId" to student.loginId,
                    "name" to student.name.take(120),
                    "role" to UserRole.STUDENT.name,
                    "status" to student.status.name,
                    "passwordHash" to passwordHash,
                    "credentialKey" to credentialKey,
                    "linkedEntityId" to student.studentId,
                    "classKey" to classKey.take(32),
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(db.collection("school_accounts").document(student.loginId), accPayload)

                val credPayload = mapOf(
                    "loginId" to student.loginId,
                    "name" to student.name.take(120),
                    "role" to UserRole.STUDENT.name,
                    "status" to student.status.name,
                    "linkedEntityId" to student.studentId,
                    "classKey" to classKey.take(32),
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(db.collection("school_credentials").document(credentialKey), credPayload)

                val studentPayload = mapOf(
                    "admissionNumber" to student.admissionNumber.take(64),
                    "name" to student.name.take(120),
                    "rollNumber" to student.rollNumber.take(32),
                    "className" to student.className.take(40),
                    "section" to student.section.take(16),
                    "classKey" to classKey.take(32),
                    "fatherName" to student.fatherName.take(120),
                    "motherName" to student.motherName.take(120),
                    "dob" to student.dob.take(32),
                    "gender" to student.gender.take(32),
                    "mobileNumber" to student.mobileNumber.take(32),
                    "address" to student.address.take(300),
                    "admissionDate" to student.admissionDate.take(32),
                    "loginId" to student.loginId,
                    "status" to student.status.name,
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(db.collection("students").document(student.studentId), studentPayload)

                val rosterPayload = mapOf(
                    "admissionNumber" to student.admissionNumber.take(64),
                    "name" to student.name.take(120),
                    "rollNumber" to student.rollNumber.take(32),
                    "className" to student.className.take(40),
                    "section" to student.section.take(16),
                    "classKey" to classKey.take(32),
                    "loginId" to student.loginId,
                    "status" to student.status.name,
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(db.collection("class_rosters").document(student.studentId), rosterPayload)
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, "students/${student.studentId}")
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeTeacherAndAccount(
        teacher: Teacher,
        classKey: String?,
        passwordHash: String,
        credentialKey: String,
        clearedTeacherIds: List<String>
    ) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            try {
                val batch = db.batch()
                val accPayload = mapOf(
                    "loginId" to teacher.loginId,
                    "name" to teacher.name.take(120),
                    "role" to UserRole.TEACHER.name,
                    "status" to teacher.status.name,
                    "passwordHash" to passwordHash,
                    "credentialKey" to credentialKey,
                    "linkedEntityId" to teacher.teacherId,
                    "classKey" to classKey?.take(32)?.ifBlank { null },
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(db.collection("school_accounts").document(teacher.loginId), accPayload)

                val credPayload = mapOf(
                    "loginId" to teacher.loginId,
                    "name" to teacher.name.take(120),
                    "role" to UserRole.TEACHER.name,
                    "status" to teacher.status.name,
                    "linkedEntityId" to teacher.teacherId,
                    "classKey" to classKey?.take(32)?.ifBlank { null },
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(db.collection("school_credentials").document(credentialKey), credPayload)

                val teacherPayload = mapOf(
                    "name" to teacher.name.take(120),
                    "assignedClasses" to teacher.assignedClasses.take(20),
                    "assignedSubjects" to teacher.assignedSubjects.take(20),
                    "classTeacherOf" to teacher.classTeacherOf?.take(40),
                    "loginId" to teacher.loginId,
                    "status" to teacher.status.name,
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(db.collection("teachers").document(teacher.teacherId), teacherPayload)

                clearedTeacherIds.forEach { oldId ->
                    batch.update(
                        db.collection("teachers").document(oldId),
                        mapOf("classTeacherOf" to null, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, "teachers/${teacher.teacherId}")
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeParentAccount(
        loginId: String,
        parentName: String,
        linkedStudentId: String,
        classKey: String?,
        passwordHash: String,
        credentialKey: String
    ) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "school_accounts/$loginId"
            try {
                val batch = db.batch()
                val accPayload = mapOf(
                    "loginId" to loginId,
                    "name" to parentName.take(120),
                    "role" to UserRole.PARENT.name,
                    "status" to AccountStatus.ACTIVE.name,
                    "passwordHash" to passwordHash,
                    "credentialKey" to credentialKey,
                    "linkedEntityId" to linkedStudentId,
                    "classKey" to classKey?.take(32)?.ifBlank { null },
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(db.collection("school_accounts").document(loginId), accPayload)

                val credPayload = mapOf(
                    "loginId" to loginId,
                    "name" to parentName.take(120),
                    "role" to UserRole.PARENT.name,
                    "status" to AccountStatus.ACTIVE.name,
                    "linkedEntityId" to linkedStudentId,
                    "classKey" to classKey?.take(32)?.ifBlank { null },
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(db.collection("school_credentials").document(credentialKey), credPayload)
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun updateAccountPasswordHash(
        loginId: String,
        newHash: String,
        newCredentialKey: String,
        oldCredentialKey: String?,
        accountName: String,
        role: UserRole,
        status: AccountStatus,
        linkedEntityId: String?,
        classKey: String?
    ) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "school_accounts/$loginId"
            try {
                val batch = db.batch()
                batch.update(
                    db.collection("school_accounts").document(loginId),
                    mapOf(
                        "passwordHash" to newHash,
                        "credentialKey" to newCredentialKey,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                val newCredPayload = mapOf(
                    "loginId" to loginId,
                    "name" to accountName.take(120),
                    "role" to role.name,
                    "status" to status.name,
                    "linkedEntityId" to linkedEntityId?.ifBlank { null },
                    "classKey" to classKey?.take(32)?.ifBlank { null },
                    "ownerUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                batch.set(db.collection("school_credentials").document(newCredentialKey), newCredPayload)

                if (!oldCredentialKey.isNullOrBlank() && oldCredentialKey != newCredentialKey && HEX64_REGEX.matches(oldCredentialKey)) {
                    batch.delete(db.collection("school_credentials").document(oldCredentialKey))
                }
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun updateAccountStatus(
        loginId: String,
        newStatus: AccountStatus,
        credentialKey: String?,
        studentId: String?,
        teacherId: String?
    ) {
        scope.launch {
            if (currentUid() == null) return@launch
            val path = "school_accounts/$loginId"
            try {
                val batch = db.batch()
                val updateMap = mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.update(db.collection("school_accounts").document(loginId), updateMap)
                if (!credentialKey.isNullOrBlank() && HEX64_REGEX.matches(credentialKey)) {
                    batch.update(db.collection("school_credentials").document(credentialKey), updateMap)
                }
                if (!studentId.isNullOrBlank()) {
                    batch.update(db.collection("students").document(studentId), updateMap)
                    batch.update(db.collection("class_rosters").document(studentId), updateMap)
                }
                if (!teacherId.isNullOrBlank()) {
                    batch.update(db.collection("teachers").document(teacherId), updateMap)
                }
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun updateTeacherClassAssignment(
        teacherId: String,
        teacherLoginId: String?,
        credentialKey: String?,
        classSection: String,
        classKey: String,
        assignedClasses: List<String>,
        clearedTeacherIds: List<String>
    ) {
        scope.launch {
            if (currentUid() == null) return@launch
            val path = "teachers/$teacherId"
            try {
                val batch = db.batch()
                batch.update(
                    db.collection("teachers").document(teacherId),
                    mapOf(
                        "classTeacherOf" to classSection.take(40),
                        "assignedClasses" to assignedClasses.take(20),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (!teacherLoginId.isNullOrBlank()) {
                    batch.update(
                        db.collection("school_accounts").document(teacherLoginId),
                        mapOf("classKey" to classKey.take(32), "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
                if (!credentialKey.isNullOrBlank() && HEX64_REGEX.matches(credentialKey)) {
                    batch.update(
                        db.collection("school_credentials").document(credentialKey),
                        mapOf("classKey" to classKey.take(32), "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
                clearedTeacherIds.forEach { oldId ->
                    batch.update(
                        db.collection("teachers").document(oldId),
                        mapOf("classTeacherOf" to null, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
                batch.commit().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeHomework(hw: Homework, classKey: String) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "homework/${hw.homeworkId}"
            try {
                val payload = mapOf(
                    "className" to hw.className.take(40),
                    "section" to hw.section.take(16),
                    "classKey" to classKey.take(32),
                    "subject" to hw.subject.take(80),
                    "title" to hw.title.take(160),
                    "description" to hw.description.take(2000),
                    "assignedDate" to hw.assignedDate.take(32),
                    "submissionDate" to hw.submissionDate.take(32),
                    "teacherName" to hw.teacherName.take(120),
                    "photoBase64" to hw.photoBase64.take(350000).ifBlank { null },
                    "createdByUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                db.collection("homework").document(hw.homeworkId).set(payload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeDiaryEntry(entry: DiaryEntry, classKey: String) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "diary_entries/${entry.diaryId}"
            try {
                val payload = mapOf(
                    "className" to entry.className.take(40),
                    "section" to entry.section.take(16),
                    "classKey" to classKey.take(32),
                    "studentId" to entry.studentId.take(128),
                    "studentName" to entry.studentName.take(120),
                    "title" to entry.title.take(160),
                    "message" to entry.message.take(2000),
                    "date" to entry.date.take(32),
                    "teacherName" to entry.teacherName.take(120),
                    "photoBase64" to entry.photoBase64.take(350000).ifBlank { null },
                    "createdByUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                db.collection("diary_entries").document(entry.diaryId).set(payload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeExamResult(result: ExamResult, classKey: String) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "exam_results/${result.resultId}"
            try {
                val payload = mapOf(
                    "studentId" to result.studentId.take(128),
                    "studentName" to result.studentName.take(120),
                    "examName" to result.examName.take(100),
                    "className" to result.className.take(40),
                    "section" to result.section.take(16),
                    "classKey" to classKey.take(32),
                    "subject" to result.subject.take(80),
                    "maxMarks" to result.maxMarks,
                    "obtainedMarks" to result.obtainedMarks,
                    "grade" to result.grade.take(16),
                    "remarks" to result.remarks.take(300),
                    "teacherName" to result.teacherName.ifBlank { "Class Teacher" }.take(120),
                    "photoBase64" to result.photoBase64.take(350000).ifBlank { null },
                    "createdByUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                db.collection("exam_results").document(result.resultId).set(payload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeAttendanceRecords(records: List<Pair<AttendanceRecord, String>>, markedBy: String) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            try {
                records.forEach { (rec, classKey) ->
                    val docRef = db.collection("attendance").document(rec.recordId)
                    val snap = docRef.get().await()
                    if (!snap.exists()) {
                        val payload = mapOf(
                            "studentId" to rec.studentId.take(128),
                            "studentName" to rec.studentName.take(120),
                            "className" to rec.className.take(40),
                            "section" to rec.section.take(16),
                            "classKey" to classKey.take(32),
                            "date" to rec.date.take(32),
                            "status" to rec.status,
                            "markedBy" to markedBy.take(120),
                            "createdByUid" to uid,
                            "schoolId" to SCHOOL_ID,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        docRef.set(payload).await()
                    } else {
                        docRef.update(
                            mapOf(
                                "status" to rec.status,
                                "markedBy" to markedBy.take(120),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "attendance")
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeLeaveRequest(leave: LeaveRequest, classKey: String) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "leave_requests/${leave.leaveId}"
            try {
                val payload = mapOf(
                    "studentId" to leave.studentId.take(128),
                    "studentName" to leave.studentName.take(120),
                    "className" to leave.className.take(40),
                    "section" to leave.section.take(16),
                    "classKey" to classKey.take(32),
                    "fromDate" to leave.fromDate.take(32),
                    "toDate" to leave.toDate.take(32),
                    "reason" to leave.reason.take(1000),
                    "status" to "PENDING",
                    "applicantUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("leave_requests").document(leave.leaveId).set(payload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun updateLeaveStatus(leaveId: String, newStatus: String, reviewedBy: String) {
        scope.launch {
            if (currentUid() == null) return@launch
            val path = "leave_requests/$leaveId"
            try {
                db.collection("leave_requests").document(leaveId).update(
                    mapOf(
                        "status" to newStatus,
                        "reviewedBy" to reviewedBy.take(120),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeTeacherLeaveRequest(leave: TeacherLeaveRequest) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "teacher_leaves/${leave.leaveId}"
            try {
                val payload = mapOf(
                    "teacherId" to leave.teacherId.take(128),
                    "teacherName" to leave.teacherName.take(120),
                    "teacherLoginId" to leave.teacherLoginId.take(64),
                    "classTeacherOf" to leave.classTeacherOf.take(40).ifBlank { null },
                    "fromDate" to leave.fromDate.take(32),
                    "toDate" to leave.toDate.take(32),
                    "reason" to leave.reason.take(1000),
                    "status" to "PENDING",
                    "applicantUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                db.collection("teacher_leaves").document(leave.leaveId).set(payload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun updateTeacherLeaveStatus(leaveId: String, newStatus: String, reviewedBy: String) {
        scope.launch {
            if (currentUid() == null) return@launch
            val path = "teacher_leaves/$leaveId"
            try {
                db.collection("teacher_leaves").document(leaveId).update(
                    mapOf(
                        "status" to newStatus,
                        "reviewedBy" to reviewedBy.take(120),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeFeeRecord(fee: FeeRecord) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "fees/${fee.feeId}"
            try {
                val payload = mapOf(
                    "studentId" to fee.studentId.take(128),
                    "studentName" to fee.studentName.take(120),
                    "className" to fee.className.take(60),
                    "feeType" to fee.feeType.take(100),
                    "totalAmount" to fee.totalAmount,
                    "paidAmount" to fee.paidAmount,
                    "dueDate" to fee.dueDate.take(32),
                    "status" to fee.status,
                    "photoBase64" to fee.photoBase64.take(350000).ifBlank { null },
                    "createdByUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                db.collection("fees").document(fee.feeId).set(payload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun updateFeePayment(feeId: String, paidAmount: Double, status: String) {
        scope.launch {
            if (currentUid() == null) return@launch
            val path = "fees/$feeId"
            try {
                db.collection("fees").document(feeId).update(
                    mapOf(
                        "paidAmount" to paidAmount,
                        "status" to status,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeNotice(notice: Notice) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "notices/${notice.noticeId}"
            try {
                val payload = mapOf(
                    "title" to notice.title.take(160),
                    "content" to notice.content.take(3000),
                    "targetAudience" to notice.targetAudience,
                    "date" to notice.date.take(32),
                    "author" to notice.author.take(120),
                    "createdByUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("notices").document(notice.noticeId).set(payload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
                _lastSyncError.value = e.localizedMessage
            }
        }
    }

    fun writeAuditLog(log: AuditLog) {
        scope.launch {
            val uid = currentUid() ?: return@launch
            val path = "audit_logs/${log.logId}"
            try {
                val payload = mapOf(
                    "action" to log.action.take(64),
                    "performedBy" to log.performedBy.take(120),
                    "targetUser" to log.targetUser.take(120),
                    "details" to log.details.take(500),
                    "actorUid" to uid,
                    "schoolId" to SCHOOL_ID,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                db.collection("audit_logs").document(log.logId).set(payload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, path)
            }
        }
    }

    private fun parseFullStudentDoc(doc: DocumentSnapshot): Student {
        return Student(
            studentId = doc.id,
            admissionNumber = doc.getString("admissionNumber").orEmpty(),
            name = doc.getString("name").orEmpty(),
            rollNumber = doc.getString("rollNumber") ?: "01",
            className = doc.getString("className").orEmpty(),
            section = doc.getString("section") ?: "A",
            fatherName = doc.getString("fatherName").orEmpty(),
            motherName = doc.getString("motherName").orEmpty(),
            dob = doc.getString("dob").orEmpty(),
            gender = doc.getString("gender").orEmpty(),
            mobileNumber = doc.getString("mobileNumber").orEmpty(),
            address = doc.getString("address").orEmpty(),
            admissionDate = doc.getString("admissionDate").orEmpty(),
            loginId = doc.getString("loginId").orEmpty(),
            status = parseAccountStatus(doc.getString("status"))
        )
    }

    private fun parseUserRole(raw: String?): UserRole {
        return UserRole.entries.firstOrNull { it.name == raw } ?: UserRole.STUDENT
    }

    private fun parseAccountStatus(raw: String?): AccountStatus {
        return AccountStatus.entries.firstOrNull { it.name == raw } ?: AccountStatus.ACTIVE
    }
}
