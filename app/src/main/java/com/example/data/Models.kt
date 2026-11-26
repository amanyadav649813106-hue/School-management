package com.example.data

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties

enum class UserRole {
    SUPER_ADMIN, TEACHER, STUDENT, PARENT
}

enum class AccountStatus {
    ACTIVE, INACTIVE, BLOCKED, SUSPENDED, PERMANENTLY_DISABLED
}

@Keep
@IgnoreExtraProperties
data class User(
    val uid: String = "",
    val loginId: String = "",
    val name: String = "",
    val role: UserRole = UserRole.STUDENT,
    val status: AccountStatus = AccountStatus.ACTIVE,
    val failedLoginAttempts: Int = 0,
    val lockoutUntil: Long = 0L,
    val mustChangePassword: Boolean = false,
    val linkedStudentId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Keep
@IgnoreExtraProperties
data class Student(
    val studentId: String = "",
    val admissionNumber: String = "",
    val name: String = "",
    val rollNumber: String = "01",
    val className: String = "",
    val section: String = "A",
    val fatherName: String = "",
    val motherName: String = "",
    val dob: String = "",
    val gender: String = "",
    val mobileNumber: String = "",
    val address: String = "",
    val admissionDate: String = "",
    val photoUrl: String = "",
    val loginId: String = "",
    val status: AccountStatus = AccountStatus.ACTIVE
)

@Keep
@IgnoreExtraProperties
data class Teacher(
    val teacherId: String = "",
    val name: String = "",
    val email: String = "",
    val mobileNumber: String = "",
    val assignedClasses: List<String> = emptyList(),
    val assignedSubjects: List<String> = emptyList(),
    val classTeacherOf: String? = null,
    val loginId: String = "",
    val status: AccountStatus = AccountStatus.ACTIVE
)

@Keep
@IgnoreExtraProperties
data class AttendanceRecord(
    val recordId: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val className: String = "",
    val section: String = "A",
    val date: String = "",
    val status: String = "PRESENT"
)

@Keep
@IgnoreExtraProperties
data class FeeRecord(
    val feeId: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val className: String = "",
    val feeType: String = "",
    val totalAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val dueDate: String = "",
    val status: String = "PENDING",
    val photoBase64: String = ""
)

@Keep
@IgnoreExtraProperties
data class Homework(
    val homeworkId: String = "",
    val className: String = "",
    val section: String = "A",
    val subject: String = "",
    val title: String = "",
    val description: String = "",
    val assignedDate: String = "",
    val submissionDate: String = "",
    val teacherName: String = "",
    val photoBase64: String = ""
)

@Keep
@IgnoreExtraProperties
data class DiaryEntry(
    val diaryId: String = "",
    val className: String = "",
    val section: String = "A",
    val studentId: String = "", // empty means sent to whole class
    val studentName: String = "All Students",
    val title: String = "",
    val message: String = "",
    val date: String = "",
    val teacherName: String = "",
    val photoBase64: String = ""
)

@Keep
@IgnoreExtraProperties
data class ExamResult(
    val resultId: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val examName: String = "",
    val className: String = "",
    val subject: String = "",
    val maxMarks: Int = 100,
    val obtainedMarks: Int = 0,
    val grade: String = "A",
    val section: String = "A",
    val remarks: String = "",
    val teacherName: String = "",
    val photoBase64: String = ""
)

@Keep
@IgnoreExtraProperties
data class Notice(
    val noticeId: String = "",
    val title: String = "",
    val content: String = "",
    val targetAudience: String = "ALL",
    val date: String = "",
    val author: String = ""
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    val logId: String = "",
    val action: String = "",
    val performedBy: String = "",
    val targetUser: String = "",
    val details: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Keep
@IgnoreExtraProperties
data class LeaveRequest(
    val leaveId: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val className: String = "",
    val section: String = "A",
    val fromDate: String = "",
    val toDate: String = "",
    val reason: String = "",
    val status: String = "PENDING",
    val reviewedBy: String = ""
)

@Keep
@IgnoreExtraProperties
data class TeacherLeaveRequest(
    val leaveId: String = "",
    val teacherId: String = "",
    val teacherName: String = "",
    val teacherLoginId: String = "",
    val classTeacherOf: String = "",
    val fromDate: String = "",
    val toDate: String = "",
    val reason: String = "",
    val status: String = "PENDING",
    val reviewedBy: String = ""
)
