package com.example

import com.example.data.LoginResult
import com.example.data.SchoolRepository
import com.example.data.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SchoolRepositoryTest {

    @Before
    fun setup() {
        SchoolRepository.reloadFromPrefsForTesting(null)
    }

    @Test
    fun adminCreatesStudent_andStudentLogsInWithTrimmedAndCaseInsensitiveId() {
        val adminLogin = SchoolRepository.login("ADM001", "admin123")
        assertTrue(adminLogin is LoginResult.Success)
        assertEquals(UserRole.SUPER_ADMIN, (adminLogin as LoginResult.Success).user.role)

        val (created, msg) = SchoolRepository.createStudentAccount(
            adminName = "Super Admin",
            customLoginId = " raj 10a ",
            customPassword = " pass123 ",
            admissionNo = "",
            name = "Raj Kumar",
            className = "Class 10",
            section = "A",
            fatherName = "Suresh Kumar",
            motherName = "Sunita Devi",
            mobile = "9876543210",
            address = "Bataganj, Digha, Patna-18"
        )
        assertTrue("Expected creation success, got: $msg", created)
        assertTrue(msg.contains("RAJ10A"))
        assertTrue(msg.contains("pass123"))

        SchoolRepository.logout()

        // Login with lowercase ID, spaces, and trailing space in password
        val studentLogin1 = SchoolRepository.login(" raj 10a ", "pass123 ")
        assertTrue("Expected student login success, got: $studentLogin1", studentLogin1 is LoginResult.Success)
        val loggedInUser = (studentLogin1 as LoginResult.Success).user
        assertEquals(UserRole.STUDENT, loggedInUser.role)
        assertEquals("RAJ10A", loggedInUser.loginId)

        // Verify matching Student profile exists
        val studentRecord = SchoolRepository.students.value.find {
            it.loginId.equals(loggedInUser.loginId, ignoreCase = true) ||
                it.studentId == loggedInUser.linkedStudentId
        }
        assertNotNull(studentRecord)
        assertEquals("Raj Kumar", studentRecord?.name)
        assertTrue(studentRecord!!.admissionNumber.startsWith("IPS-2026-"))
    }

    @Test
    fun classTeacherMappingAndAdminOnlyPasswordControlsWorkCorrectly() {
        // Log in as Super Admin
        assertTrue(SchoolRepository.login("ADM001", "admin123") is LoginResult.Success)

        val (stuOk, _) = SchoolRepository.createStudentAccount(
            adminName = "Super Admin",
            customLoginId = "STU001",
            customPassword = "stu123",
            admissionNo = "2026-01",
            name = "Aman Singh",
            className = "Class 10",
            section = "A",
            fatherName = "",
            motherName = "",
            mobile = "",
            address = ""
        )
        assertTrue(stuOk)

        val (tchOk, _) = SchoolRepository.createTeacherAccount(
            adminName = "Super Admin",
            customLoginId = "TCH001",
            customPassword = "tch123",
            name = "Rakesh Sharma",
            mobile = "9999999999",
            classTeacherOf = "Class 10-A",
            subjects = "Mathematics, Physics"
        )
        assertTrue(tchOk)

        val classTeacher = SchoolRepository.getClassTeacherFor("Class 10", "A")
        assertNotNull(classTeacher)
        assertEquals("Rakesh Sharma", classTeacher?.name)

        // Admin resets student and teacher passwords
        assertTrue(SchoolRepository.resetPassword("Super Admin", "STU001", "newpass99").first)
        assertTrue(SchoolRepository.resetPassword("Super Admin", "TCH001", "teach999").first)

        // Admin changes own password (wrong current password rejected, right current password accepted)
        assertFalse(SchoolRepository.changeAdminPassword("wrongpass", "admin999").first)
        assertTrue(SchoolRepository.changeAdminPassword("admin123", "admin999").first)

        // Logout -> old admin password fails, new admin password works
        SchoolRepository.logout()
        assertTrue(SchoolRepository.login("ADM001", "admin123") is LoginResult.Error)
        assertTrue(SchoolRepository.login("ADM001", "admin999") is LoginResult.Success)

        // Student logs in with Admin-updated password -> student CANNOT change any password
        SchoolRepository.logout()
        assertTrue(SchoolRepository.login("stu001", "newpass99") is LoginResult.Success)
        assertFalse(SchoolRepository.changeAdminPassword("admin999", "hack123").first)
        assertFalse(SchoolRepository.resetPassword("Aman Singh", "STU001", "hack123").first)

        // Teacher logs in with Admin-updated password -> teacher CANNOT change any password
        SchoolRepository.logout()
        assertTrue(SchoolRepository.login("tch001", "teach999") is LoginResult.Success)
        assertFalse(SchoolRepository.changeAdminPassword("admin999", "hack123").first)
        assertFalse(SchoolRepository.resetPassword("Rakesh Sharma", "TCH001", "hack123").first)
    }

    @Test
    fun teacherDiaryExamResultsAndSelfLeaveWorkflowWorksEndToEnd() {
        assertTrue(SchoolRepository.login("ADM001", "admin123") is LoginResult.Success)

        assertTrue(
            SchoolRepository.createStudentAccount(
                adminName = "Super Admin",
                customLoginId = "STU010",
                customPassword = "stu123",
                admissionNo = "IPS-2026-010",
                name = "Riya Kumari",
                className = "Class 8",
                section = "B",
                fatherName = "Manoj Kumar",
                motherName = "Kavita Devi",
                mobile = "9876500001",
                address = "Patna-18"
            ).first
        )
        assertTrue(
            SchoolRepository.createTeacherAccount(
                adminName = "Super Admin",
                customLoginId = "TCH010",
                customPassword = "tch123",
                name = "Sunil Verma",
                mobile = "9876500002",
                classTeacherOf = "Class 8-B",
                subjects = "Science, Maths"
            ).first
        )

        val student = SchoolRepository.students.value.first { it.loginId == "STU010" }
        val teacher = SchoolRepository.teachers.value.first { it.loginId == "TCH010" }

        // Teacher logs in
        SchoolRepository.logout()
        assertTrue(SchoolRepository.login("TCH010", "tch123") is LoginResult.Success)

        // 1. Send Diary (Whole Class + Personal)
        val (diaryOk, _) = SchoolRepository.addDiaryEntry(
            teacherName = teacher.name,
            className = "Class 8",
            section = "B",
            studentId = "",
            studentName = "All Students",
            title = "PTM Notice",
            message = "Parents are requested to attend PTM on Saturday."
        )
        assertTrue(diaryOk)
        assertEquals(1, SchoolRepository.diaryEntries.value.size)

        // 2. Send Exam Result with validation and auto-grade
        assertFalse(
            SchoolRepository.addExamResult(
                teacherName = teacher.name,
                student = student,
                examName = "Unit Test 1",
                subject = "Science",
                maxMarks = 50,
                obtainedMarks = 60
            ).first
        )
        val (resOk, _) = SchoolRepository.addExamResult(
            teacherName = teacher.name,
            student = student,
            examName = "Unit Test 1",
            subject = "Science",
            maxMarks = 50,
            obtainedMarks = 46,
            remarks = "Excellent performance"
        )
        assertTrue(resOk)
        val published = SchoolRepository.exams.value.first()
        assertEquals("A+", published.grade)
        assertEquals("Excellent performance", published.remarks)

        // 3. Student submits leave -> Teacher approves
        SchoolRepository.submitLeaveRequest(
            studentId = student.studentId,
            studentName = student.name,
            className = student.className,
            section = student.section,
            fromDate = "25-11-2026",
            toDate = "26-11-2026",
            reason = "Fever"
        )
        val stuLeaveId = SchoolRepository.leaveRequests.value.first().leaveId
        SchoolRepository.updateLeaveStatus(stuLeaveId, "APPROVED", teacher.name)
        assertEquals("APPROVED", SchoolRepository.leaveRequests.value.first().status)

        // 4. Teacher applies for own leave -> Teacher CANNOT self-approve; Admin CAN approve
        val (tLeaveOk, _) = SchoolRepository.submitTeacherLeaveRequest(
            teacherId = teacher.teacherId,
            teacherName = teacher.name,
            teacherLoginId = teacher.loginId,
            classTeacherOf = teacher.classTeacherOf ?: "",
            fromDate = "28-11-2026",
            toDate = "29-11-2026",
            reason = "Family function"
        )
        assertTrue(tLeaveOk)
        val tLeaveId = SchoolRepository.teacherLeaveRequests.value.first().leaveId
        assertFalse(SchoolRepository.updateTeacherLeaveStatus(tLeaveId, "APPROVED", teacher.name))
        assertEquals("PENDING", SchoolRepository.teacherLeaveRequests.value.first().status)

        // Admin logs in and approves teacher leave
        SchoolRepository.logout()
        assertTrue(SchoolRepository.login("ADM001", "admin123") is LoginResult.Success)
        assertTrue(SchoolRepository.updateTeacherLeaveStatus(tLeaveId, "APPROVED", "Super Admin"))
        assertEquals("APPROVED", SchoolRepository.teacherLeaveRequests.value.first().status)
    }

    @Test
    fun photoAttachmentsAndStrictStudentZeroPermissionGuardWorkCorrectly() {
        assertTrue(SchoolRepository.login("ADM001", "admin123") is LoginResult.Success)

        assertTrue(
            SchoolRepository.createStudentAccount(
                adminName = "Super Admin",
                customLoginId = "STU101",
                customPassword = "pass101",
                admissionNo = "IPS-2026-101",
                name = "Aarav Kumar",
                className = "Class 10",
                section = "A",
                fatherName = "Rajesh Kumar",
                motherName = "Meena Devi",
                mobile = "9876500101",
                address = "Patna-18"
            ).first
        )
        assertTrue(
            SchoolRepository.createStudentAccount(
                adminName = "Super Admin",
                customLoginId = "STU102",
                customPassword = "pass102",
                admissionNo = "IPS-2026-102",
                name = "Priya Verma",
                className = "Class 9",
                section = "B",
                fatherName = "Suresh Verma",
                motherName = "Anita Devi",
                mobile = "9876500102",
                address = "Patna-18"
            ).first
        )
        assertTrue(
            SchoolRepository.createTeacherAccount(
                adminName = "Super Admin",
                customLoginId = "TCH101",
                customPassword = "tch101",
                name = "Deepak Sir",
                mobile = "9876500201",
                classTeacherOf = "Class 10-A",
                subjects = "Maths"
            ).first
        )

        val stu1 = SchoolRepository.students.value.first { it.loginId == "STU101" }
        val stu2 = SchoolRepository.students.value.first { it.loginId == "STU102" }

        // Admin attaches Fee receipt photo
        assertTrue(
            SchoolRepository.addFeeRecord(
                adminName = "Super Admin",
                student = stu1,
                feeType = "Tuition Fee",
                amount = 2500.0,
                dueDate = "30-11-2026",
                photoBase64 = "FEE_RECEIPT_PHOTO_B64"
            )
        )
        assertEquals("FEE_RECEIPT_PHOTO_B64", SchoolRepository.fees.value.first().photoBase64)

        // Teacher logs in and attaches photos to Homework, Diary, and Exam Result
        SchoolRepository.logout()
        assertTrue(SchoolRepository.login("TCH101", "tch101") is LoginResult.Success)

        assertTrue(
            SchoolRepository.addHomework(
                teacherName = "Deepak Sir",
                className = "Class 10",
                section = "A",
                subject = "Maths",
                title = "Trigonometry Sheet",
                description = "Solve attached worksheet",
                submissionDate = "28-11-2026",
                photoBase64 = "HW_PHOTO_B64"
            )
        )
        assertEquals("HW_PHOTO_B64", SchoolRepository.homework.value.first().photoBase64)

        assertTrue(
            SchoolRepository.addDiaryEntry(
                teacherName = "Deepak Sir",
                className = "Class 10",
                section = "A",
                studentId = stu1.studentId,
                studentName = stu1.name,
                title = "Personal Diary",
                message = "Signed page attached",
                photoBase64 = "DIARY_PHOTO_B64"
            ).first
        )
        assertEquals("DIARY_PHOTO_B64", SchoolRepository.diaryEntries.value.first().photoBase64)

        assertTrue(
            SchoolRepository.addExamResult(
                teacherName = "Deepak Sir",
                student = stu1,
                examName = "Half Yearly",
                subject = "Maths",
                maxMarks = 100,
                obtainedMarks = 94,
                remarks = "Topper",
                photoBase64 = "RESULT_PHOTO_B64"
            ).first
        )
        assertEquals("RESULT_PHOTO_B64", SchoolRepository.exams.value.first().photoBase64)

        // Student 1 logs in -> ZERO permissions except submitting OWN leave request
        SchoolRepository.logout()
        assertTrue(SchoolRepository.login("STU101", "pass101") is LoginResult.Success)

        // Blocked from every other mutation
        assertFalse(SchoolRepository.addHomework("Aarav", "Class 10", "A", "Maths", "Hack", "Hack", "30-11-2026"))
        assertFalse(SchoolRepository.addDiaryEntry("Aarav", "Class 10", "A", "", "All", "Hack", "Hack").first)
        assertFalse(SchoolRepository.addExamResult("Aarav", stu1, "Hack", "Maths", 100, 100).first)
        assertFalse(SchoolRepository.addFeeRecord("Aarav", stu1, "Hack", 1.0, "30-11-2026"))
        assertFalse(SchoolRepository.addNotice("Aarav", "Hack", "Hack"))
        assertFalse(SchoolRepository.submitTeacherLeaveRequest("t1", "Aarav", "STU101", "", "25-11-2026", "26-11-2026", "Hack").first)
        assertFalse(SchoolRepository.createStudentAccount("Aarav", "HACK1", "1234", "", "Hack", "Class 10", "A", "", "", "", "").first)
        assertFalse(SchoolRepository.resetPassword("Aarav", "STU102", "hack999").first)
        assertFalse(SchoolRepository.changeAdminPassword("admin123", "hack999").first)

        // Blocked from submitting a leave request for another student (stu2)
        assertFalse(
            SchoolRepository.submitLeaveRequest(
                studentId = stu2.studentId,
                studentName = stu2.name,
                className = stu2.className,
                section = stu2.section,
                fromDate = "25-11-2026",
                toDate = "26-11-2026",
                reason = "Forged leave"
            )
        )

        // Allowed to submit leave request for OWN studentId (stu1)
        assertTrue(
            SchoolRepository.submitLeaveRequest(
                studentId = stu1.studentId,
                studentName = stu1.name,
                className = stu1.className,
                section = stu1.section,
                fromDate = "25-11-2026",
                toDate = "26-11-2026",
                reason = "Medical checkup"
            )
        )
        assertEquals(1, SchoolRepository.leaveRequests.value.size)
        assertEquals(stu1.studentId, SchoolRepository.leaveRequests.value.first().studentId)

        // Blocked from self-approving own leave request
        val ownLeaveId = SchoolRepository.leaveRequests.value.first().leaveId
        SchoolRepository.updateLeaveStatus(ownLeaveId, "APPROVED", stu1.name)
        assertEquals("PENDING", SchoolRepository.leaveRequests.value.first().status)
    }

    @Test
    fun securityHardening_pbkdf2Hashing_loginIdValidation_lockout_andTerminalLeaveLock() {
        // 1. PBKDF2-HMAC-SHA256 deterministic 64-hex output & domain separation
        val h1 = SchoolRepository.hashPassword("STU001", "Pass@123")
        val h2 = SchoolRepository.hashPassword("stu001", "Pass@123")
        val hOtherId = SchoolRepository.hashPassword("STU002", "Pass@123")
        val hOtherPass = SchoolRepository.hashPassword("STU001", "Pass@124")
        assertEquals(64, h1.length)
        assertTrue(h1.matches(Regex("^[a-f0-9]{64}$")))
        assertEquals(h1, h2)
        assertFalse(h1 == hOtherId)
        assertFalse(h1 == hOtherPass)

        val credKey = SchoolRepository.deriveCredentialKey("STU001", h1)
        assertEquals(64, credKey.length)
        assertTrue(credKey.matches(Regex("^[a-f0-9]{64}$")))
        assertFalse(credKey == h1)

        // 2. Default Admin password detection updates live
        assertTrue(SchoolRepository.isUsingDefaultAdminPassword())
        assertTrue(SchoolRepository.isDefaultAdminPasswordActive.value)
        assertTrue(SchoolRepository.login("ADM001", "admin123") is LoginResult.Success)
        assertTrue(SchoolRepository.changeAdminPassword("admin123", "StrongAdmin#2026").first)
        assertFalse(SchoolRepository.isUsingDefaultAdminPassword())
        assertFalse(SchoolRepository.isDefaultAdminPasswordActive.value)

        // 3. Invalid Login IDs (path traversal / illegal chars) rejected
        assertFalse(
            SchoolRepository.createStudentAccount(
                "Super Admin", "../ADM", "pass1234", "", "Bad", "Class 10", "A", "", "", "", ""
            ).first
        )
        assertFalse(
            SchoolRepository.createTeacherAccount(
                "Super Admin", "TCH/001", "pass1234", "Bad Teacher", "", "Class 10-A", "Math"
            ).first
        )
        assertTrue(SchoolRepository.login("STU/001", "pass1234") is LoginResult.Error)

        // Create valid student & teacher
        assertTrue(
            SchoolRepository.createStudentAccount(
                "Super Admin", "STU_SEC1", "secPass1", "IPS-SEC-1", "Kabir", "Class 10", "A", "", "", "", ""
            ).first
        )
        assertTrue(
            SchoolRepository.createTeacherAccount(
                "Super Admin", "TCH_SEC1", "tchPass1", "Meera Mam", "", "Class 10-A", "English"
            ).first
        )
        val stu = SchoolRepository.students.value.first { it.loginId == "STU_SEC1" }

        // 4. Fee bounds validation rejects <= 0 or > 1,000,000
        assertFalse(SchoolRepository.addFeeRecord("Super Admin", stu, "Tuition", -100.0, "30-11-2026"))
        assertFalse(SchoolRepository.addFeeRecord("Super Admin", stu, "Tuition", 0.0, "30-11-2026"))
        assertFalse(SchoolRepository.addFeeRecord("Super Admin", stu, "Tuition", 5_000_000.0, "30-11-2026"))
        assertTrue(SchoolRepository.addFeeRecord("Super Admin", stu, "Tuition", 2000.0, "30-11-2026"))

        // 5. Brute-force 5-attempt lockout blocks even valid password while locked
        SchoolRepository.logout()
        repeat(4) {
            assertTrue(SchoolRepository.login("STU_SEC1", "wrongpass") is LoginResult.Error)
        }
        assertTrue(SchoolRepository.login("STU_SEC1", "wrongpass") is LoginResult.Locked)
        assertTrue(SchoolRepository.login("STU_SEC1", "secPass1") is LoginResult.Locked)

        // Admin password reset clears lockout
        assertTrue(SchoolRepository.login("ADM001", "StrongAdmin#2026") is LoginResult.Success)
        assertTrue(SchoolRepository.resetPassword("Super Admin", "STU_SEC1", "secPass2").first)
        SchoolRepository.logout()
        assertTrue(SchoolRepository.login("STU_SEC1", "secPass2") is LoginResult.Success)

        // 6. Terminal leave status lock for Teacher
        assertTrue(
            SchoolRepository.submitLeaveRequest(
                stu.studentId, stu.name, stu.className, stu.section, "01-12-2026", "02-12-2026", "Sick"
            )
        )
        val leaveId = SchoolRepository.leaveRequests.value.first().leaveId
        SchoolRepository.logout()
        assertTrue(SchoolRepository.login("TCH_SEC1", "tchPass1") is LoginResult.Success)

        // Invalid status string ignored
        SchoolRepository.updateLeaveStatus(leaveId, "HACKED", "Meera Mam")
        assertEquals("PENDING", SchoolRepository.leaveRequests.value.first { it.leaveId == leaveId }.status)

        // Approve once -> locked for Teacher
        SchoolRepository.updateLeaveStatus(leaveId, "APPROVED", "Meera Mam")
        assertEquals("APPROVED", SchoolRepository.leaveRequests.value.first { it.leaveId == leaveId }.status)

        // Second mutation by Teacher blocked by terminal lock
        SchoolRepository.updateLeaveStatus(leaveId, "REJECTED", "Meera Mam")
        assertEquals("APPROVED", SchoolRepository.leaveRequests.value.first { it.leaveId == leaveId }.status)
    }
}


