package com.example.ui.teacher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SchoolRepository
import com.example.data.UserRole
import com.example.ui.components.AttachedPhotoThumbnail
import com.example.ui.components.FullScreenPhotoDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeacherDashboardScreen(onLogout: () -> Unit) {
    val currentUser by SchoolRepository.currentUser.collectAsState()
    val teachers by SchoolRepository.teachers.collectAsState()
    val students by SchoolRepository.students.collectAsState()
    val homeworkList by SchoolRepository.homework.collectAsState()
    val diaryEntries by SchoolRepository.diaryEntries.collectAsState()
    val examResults by SchoolRepository.exams.collectAsState()
    val leaveRequests by SchoolRepository.leaveRequests.collectAsState()
    val teacherLeaves by SchoolRepository.teacherLeaveRequests.collectAsState()
    val lastSyncError by SchoolRepository.lastSyncError.collectAsState()

    if (currentUser?.role != UserRole.TEACHER) {
        LaunchedEffect(currentUser?.role) {
            onLogout()
        }
        return
    }

    // Strict isolation: ONLY match the logged-in teacher's own profile
    val teacher = teachers.find {
        it.loginId.equals(currentUser?.loginId, ignoreCase = true)
    }

    val teacherName = teacher?.name ?: currentUser?.name ?: "Teacher"
    val teacherId = teacher?.teacherId ?: currentUser?.uid ?: "t_self"
    val teacherLoginId = teacher?.loginId ?: currentUser?.loginId ?: "TCH"
    val defaultSubject = teacher?.assignedSubjects?.firstOrNull() ?: "Mathematics"

    val assignedClasses = remember(teacher) {
        val list = mutableListOf<String>()
        teacher?.classTeacherOf?.let { if (it.isNotBlank()) list.add(it) }
        teacher?.assignedClasses?.forEach { if (it.isNotBlank() && it !in list) list.add(it) }
        if (list.isEmpty()) list.add("Class 10-A")
        list
    }

    var selectedClass by remember(assignedClasses) { mutableStateOf(assignedClasses.first()) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Attendance, 1: Homework, 2: Diary, 3: Results, 4: Leaves
    var leavesSubTab by remember { mutableIntStateOf(0) } // 0: Student Leaves, 1: My Leave (Self)
    val attendanceStatusMap = remember { mutableStateMapOf<String, String>() }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    // Dialog states
    var showAddHomeworkDialog by remember { mutableStateOf(false) }
    var showSendDiaryDialog by remember { mutableStateOf(false) }
    var showSendResultDialog by remember { mutableStateOf(false) }
    var showApplyLeaveDialog by remember { mutableStateOf(false) }
    var fullScreenPhoto by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Filtered data for teacher's class(es)
    val classStudents = remember(students, selectedClass) {
        students.filter {
            SchoolRepository.matchesClassAndSection(it.className, it.section, selectedClass)
        }
    }
    val myClassHomework = remember(homeworkList, assignedClasses) {
        homeworkList.filter { hw ->
            assignedClasses.any { cls ->
                SchoolRepository.matchesClassAndSection(hw.className, hw.section, cls)
            }
        }
    }
    val myClassDiary = remember(diaryEntries, assignedClasses) {
        diaryEntries.filter { entry ->
            assignedClasses.any { cls ->
                SchoolRepository.matchesClassAndSection(entry.className, entry.section, cls)
            }
        }
    }
    val myClassResults = remember(examResults, assignedClasses) {
        examResults.filter { res ->
            assignedClasses.any { cls ->
                SchoolRepository.matchesClassAndSection(res.className, res.section, cls)
            }
        }
    }
    val myClassLeaves = remember(leaveRequests, assignedClasses) {
        leaveRequests.filter { leave ->
            assignedClasses.any { cls ->
                SchoolRepository.matchesClassAndSection(leave.className, leave.section, cls)
            }
        }
    }
    val myOwnLeaves = remember(teacherLeaves, teacherLoginId, teacherId) {
        teacherLeaves.filter {
            it.teacherLoginId.equals(teacherLoginId, ignoreCase = true) || it.teacherId == teacherId
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.school_logo),
                            contentDescription = "Ideal Public School Logo",
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "IDEAL PUBLIC SCHOOL",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Text(
                                text = "Bataganj, Digha, Patna-18 • Teacher Portal",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            SchoolRepository.logout()
                            onLogout()
                        },
                        modifier = Modifier.testTag("teacher_logout_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Logout",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.CheckCircle, contentDescription = "Attendance") },
                    label = { Text("Attend", maxLines = 1) },
                    modifier = Modifier.testTag("teacher_nav_attendance")
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Book, contentDescription = "Homework") },
                    label = { Text("HW", maxLines = 1) },
                    modifier = Modifier.testTag("teacher_nav_homework")
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Diary") },
                    label = { Text("Diary", maxLines = 1) },
                    modifier = Modifier.testTag("teacher_nav_diary")
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Assessment, contentDescription = "Results") },
                    label = { Text("Results", maxLines = 1) },
                    modifier = Modifier.testTag("teacher_nav_results")
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.AutoMirrored.Filled.EventNote, contentDescription = "Leaves") },
                    label = { Text("Leaves", maxLines = 1) },
                    modifier = Modifier.testTag("teacher_nav_leaves")
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            if (lastSyncError != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = "Sync Warning",
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Cloud sync warning: $lastSyncError",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        IconButton(onClick = { SchoolRepository.clearLastSyncError() }) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Dismiss sync warning",
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
            // Teacher Identity Banner
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = teacherName.take(1).uppercase(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(teacherName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Class Teacher: ${teacher?.classTeacherOf ?: "Subject Faculty"}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Subjects: ${teacher?.assignedSubjects?.joinToString(", ") ?: "General"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (feedbackMessage != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(feedbackMessage!!, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        IconButton(onClick = { feedbackMessage = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss")
                        }
                    }
                }
            }

            when (selectedTab) {
                // TAB 0: ATTENDANCE
                0 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    ) {
                        Text("Daily Attendance", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(assignedClasses) { cls ->
                                FilterChip(
                                    selected = selectedClass == cls,
                                    onClick = { selectedClass = cls },
                                    label = { Text(cls) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (classStudents.isEmpty()) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text("No students enrolled in $selectedClass yet.", modifier = Modifier.padding(20.dp))
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(classStudents, key = { it.studentId }) { student ->
                                    val currentStatus = attendanceStatusMap[student.studentId] ?: "PRESENT"
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .padding(14.dp)
                                                .fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(student.name, fontWeight = FontWeight.Bold)
                                                Text("Roll: ${student.rollNumber} • Adm: ${student.admissionNumber}", style = MaterialTheme.typography.bodySmall)
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                FilterChip(
                                                    selected = currentStatus == "PRESENT",
                                                    onClick = { attendanceStatusMap[student.studentId] = "PRESENT" },
                                                    label = { Text("P") }
                                                )
                                                FilterChip(
                                                    selected = currentStatus == "ABSENT",
                                                    onClick = { attendanceStatusMap[student.studentId] = "ABSENT" },
                                                    label = { Text("A") }
                                                )
                                                FilterChip(
                                                    selected = currentStatus == "LATE",
                                                    onClick = { attendanceStatusMap[student.studentId] = "LATE" },
                                                    label = { Text("L") }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Button(
                            onClick = {
                                val mapToSave = classStudents.associate { stu ->
                                    stu.studentId to (attendanceStatusMap[stu.studentId] ?: "PRESENT")
                                }
                                SchoolRepository.saveDailyAttendance(teacherName, selectedClass, mapToSave)
                                feedbackMessage = "Attendance saved & synced for $selectedClass."
                            },
                            enabled = classStudents.isNotEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .testTag("submit_attendance_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save $selectedClass Attendance")
                        }
                    }
                }

                // TAB 1: HOMEWORK
                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Homework", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Button(
                                onClick = { showAddHomeworkDialog = true },
                                modifier = Modifier.testTag("assign_homework_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Assign")
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (myClassHomework.isEmpty()) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text("No homework published yet. Tap 'Assign' to send homework live to students.", modifier = Modifier.padding(20.dp))
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(myClassHomework, key = { it.homeworkId }) { hw ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Text(hw.title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text("Subject: ${hw.subject} | Class: ${hw.className}-${hw.section}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                            Text(hw.description, style = MaterialTheme.typography.bodyMedium)
                                            AttachedPhotoThumbnail(
                                                photoBase64 = hw.photoBase64,
                                                label = hw.title,
                                                onClick = { fullScreenPhoto = hw.title to hw.photoBase64 }
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text("Due: ${hw.submissionDate} | By: ${hw.teacherName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 2: SCHOOL DIARY
                2 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Class Diary", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Button(
                                onClick = { showSendDiaryDialog = true },
                                modifier = Modifier.testTag("send_diary_button")
                            ) {
                                Icon(Icons.Default.EditNote, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Send Diary")
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(assignedClasses) { cls ->
                                FilterChip(
                                    selected = selectedClass == cls,
                                    onClick = { selectedClass = cls },
                                    label = { Text(cls) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (myClassDiary.isEmpty()) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "No diary notes sent yet. Tap 'Send Diary' to send daily notes to the whole class or an individual student.",
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(myClassDiary, key = { it.diaryId }) { entry ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(entry.title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer
                                                ) {
                                                    Text(
                                                        text = entry.studentName,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(entry.message, style = MaterialTheme.typography.bodyMedium)
                                            AttachedPhotoThumbnail(
                                                photoBase64 = entry.photoBase64,
                                                label = entry.title,
                                                onClick = { fullScreenPhoto = entry.title to entry.photoBase64 }
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = "Class: ${entry.className}-${entry.section} • ${entry.date} • By: ${entry.teacherName}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 3: EXAM RESULTS
                3 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Exam Results", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Button(
                                onClick = { showSendResultDialog = true },
                                modifier = Modifier.testTag("send_result_button")
                            ) {
                                Icon(Icons.Default.Publish, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Send Result")
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(assignedClasses) { cls ->
                                FilterChip(
                                    selected = selectedClass == cls,
                                    onClick = { selectedClass = cls },
                                    label = { Text(cls) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (myClassResults.isEmpty()) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "No exam results sent yet. Tap 'Send Result' to publish marks & grades live to students and parents.",
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(myClassResults, key = { it.resultId }) { res ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(res.studentName, fontWeight = FontWeight.Bold)
                                                    Text("${res.examName} • ${res.subject}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer
                                                ) {
                                                    Text(
                                                        text = "${res.obtainedMarks}/${res.maxMarks} (${res.grade})",
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            if (res.remarks.isNotBlank()) {
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text("Remarks: ${res.remarks}", style = MaterialTheme.typography.bodySmall)
                                            }
                                            AttachedPhotoThumbnail(
                                                photoBase64 = res.photoBase64,
                                                label = "${res.studentName} - ${res.examName}",
                                                onClick = { fullScreenPhoto = "${res.studentName} • ${res.examName} (${res.subject})" to res.photoBase64 }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 4: LEAVES (Student Leave Approvals + Teacher Own Leave)
                4 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = leavesSubTab == 0,
                                onClick = { leavesSubTab = 0 },
                                label = { Text("Student Leaves (${myClassLeaves.count { it.status == "PENDING" }})") },
                                modifier = Modifier.weight(1f).testTag("teacher_student_leaves_tab")
                            )
                            FilterChip(
                                selected = leavesSubTab == 1,
                                onClick = { leavesSubTab = 1 },
                                label = { Text("My Leave (${myOwnLeaves.size})") },
                                modifier = Modifier.weight(1f).testTag("teacher_self_leaves_tab")
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        if (leavesSubTab == 0) {
                            Text("Student Leave Approvals", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(8.dp))

                            if (myClassLeaves.isEmpty()) {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Text("No student leave requests for your assigned classes.", modifier = Modifier.padding(20.dp))
                                }
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(myClassLeaves, key = { it.leaveId }) { leave ->
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                        ) {
                                            Column(modifier = Modifier.padding(16.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(leave.studentName, fontWeight = FontWeight.Bold)
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = when (leave.status) {
                                                            "APPROVED" -> MaterialTheme.colorScheme.primaryContainer
                                                            "REJECTED" -> MaterialTheme.colorScheme.errorContainer
                                                            else -> MaterialTheme.colorScheme.surfaceVariant
                                                        }
                                                    ) {
                                                        Text(
                                                            leave.status,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text("Class: ${leave.className}-${leave.section} | Dates: ${leave.fromDate} to ${leave.toDate}", style = MaterialTheme.typography.bodySmall)
                                                Text("Reason: ${leave.reason}", style = MaterialTheme.typography.bodyMedium)

                                                if (leave.status == "PENDING") {
                                                    Spacer(modifier = Modifier.height(10.dp))
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Button(
                                                            onClick = {
                                                                SchoolRepository.updateLeaveStatus(leave.leaveId, "APPROVED", teacherName)
                                                                feedbackMessage = "Approved leave for ${leave.studentName}."
                                                            },
                                                            modifier = Modifier.weight(1f).testTag("approve_student_leave_${leave.leaveId}")
                                                        ) {
                                                            Text("Approve")
                                                        }
                                                        OutlinedButton(
                                                            onClick = {
                                                                SchoolRepository.updateLeaveStatus(leave.leaveId, "REJECTED", teacherName)
                                                                feedbackMessage = "Rejected leave for ${leave.studentName}."
                                                            },
                                                            modifier = Modifier.weight(1f).testTag("reject_student_leave_${leave.leaveId}")
                                                        ) {
                                                            Text("Reject")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("My Leave Applications", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Button(
                                    onClick = { showApplyLeaveDialog = true },
                                    modifier = Modifier.testTag("teacher_apply_leave_button")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Apply Leave")
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))

                            if (myOwnLeaves.isEmpty()) {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        "You haven't applied for leave yet. Tap 'Apply Leave' to send a leave request to School Admin.",
                                        modifier = Modifier.padding(20.dp)
                                    )
                                }
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(myOwnLeaves, key = { it.leaveId }) { leave ->
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                        ) {
                                            Column(modifier = Modifier.padding(16.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("${leave.fromDate} → ${leave.toDate}", fontWeight = FontWeight.Bold)
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = when (leave.status) {
                                                            "APPROVED" -> MaterialTheme.colorScheme.primaryContainer
                                                            "REJECTED" -> MaterialTheme.colorScheme.errorContainer
                                                            else -> MaterialTheme.colorScheme.surfaceVariant
                                                        }
                                                    ) {
                                                        Text(
                                                            leave.status,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold
                                                        )
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(4.dp))
                                                Text("Reason: ${leave.reason}", style = MaterialTheme.typography.bodyMedium)
                                                if (leave.reviewedBy.isNotBlank()) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Text("Reviewed by: ${leave.reviewedBy}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddHomeworkDialog) {
        AssignHomeworkDialog(
            selectedClass = selectedClass,
            defaultSubject = defaultSubject,
            teacherName = teacherName,
            onDismiss = { showAddHomeworkDialog = false },
            onSaved = { msg ->
                showAddHomeworkDialog = false
                feedbackMessage = msg
            }
        )
    }

    if (showSendDiaryDialog) {
        SendDiaryDialog(
            selectedClass = selectedClass,
            classStudents = classStudents,
            teacherName = teacherName,
            onDismiss = { showSendDiaryDialog = false },
            onSent = { msg ->
                showSendDiaryDialog = false
                feedbackMessage = msg
            }
        )
    }

    if (showSendResultDialog) {
        SendExamResultDialog(
            selectedClass = selectedClass,
            classStudents = classStudents,
            defaultSubject = defaultSubject,
            teacherName = teacherName,
            onDismiss = { showSendResultDialog = false },
            onSent = { msg ->
                showSendResultDialog = false
                feedbackMessage = msg
            }
        )
    }

    if (showApplyLeaveDialog) {
        ApplyTeacherLeaveDialog(
            teacherId = teacherId,
            teacherName = teacherName,
            teacherLoginId = teacherLoginId,
            classTeacherOf = teacher?.classTeacherOf ?: "",
            onDismiss = { showApplyLeaveDialog = false },
            onSubmitted = { msg ->
                showApplyLeaveDialog = false
                feedbackMessage = msg
            }
        )
    }

    fullScreenPhoto?.let { (title, photo) ->
        FullScreenPhotoDialog(
            title = title,
            photoBase64 = photo,
            onDismiss = { fullScreenPhoto = null }
        )
    }
}
