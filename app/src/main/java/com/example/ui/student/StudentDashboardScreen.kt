package com.example.ui.student

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.SchoolRepository
import com.example.data.UserRole
import com.example.ui.components.AttachedPhotoThumbnail
import com.example.ui.components.FullScreenPhotoDialog
import kotlinx.coroutines.launch

private enum class StudentModal {
    NONE, ATTENDANCE, DIARY, RESULTS, FEES, NOTICES, PROFILE, TIMETABLE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentDashboardScreen(onLogout: () -> Unit) {
    val currentUser by SchoolRepository.currentUser.collectAsState()
    val students by SchoolRepository.students.collectAsState()
    val teachers by SchoolRepository.teachers.collectAsState()
    val homeworkList by SchoolRepository.homework.collectAsState()
    val diaryEntries by SchoolRepository.diaryEntries.collectAsState()
    val attendanceList by SchoolRepository.attendance.collectAsState()
    val examResults by SchoolRepository.exams.collectAsState()
    val feeRecords by SchoolRepository.fees.collectAsState()
    val notices by SchoolRepository.notices.collectAsState()
    val leaveRequests by SchoolRepository.leaveRequests.collectAsState()
    val scope = rememberCoroutineScope()

    if (currentUser?.role != UserRole.STUDENT) {
        LaunchedEffect(currentUser?.role) {
            onLogout()
        }
        return
    }

    val student = students.find {
        it.loginId.equals(currentUser?.loginId, ignoreCase = true) ||
            (!currentUser?.linkedStudentId.isNullOrBlank() && it.studentId == currentUser?.linkedStudentId)
    }

    if (student == null) {
        var isRetrying by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text("Loading Student Profile...", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Button(
                        enabled = !isRetrying,
                        onClick = {
                            isRetrying = true
                            scope.launch {
                                SchoolRepository.retryActiveUserProfileSync()
                                isRetrying = false
                            }
                        },
                        modifier = Modifier.testTag("student_retry_sync_button")
                    ) {
                        Text(if (isRetrying) "Syncing..." else "Retry Sync")
                    }
                    OutlinedButton(onClick = {
                        SchoolRepository.logout()
                        onLogout()
                    }) {
                        Text("Back to Login")
                    }
                }
            }
        }
        return
    }

    // Dynamically resolves the assigned Class Teacher for this student's class & section
    val classTeacher = remember(student.className, student.section, teachers) {
        SchoolRepository.getClassTeacherFor(student.className, student.section, teachers)
    }
    val classTeacherDisplay = classTeacher?.name ?: "Class Teacher Not Assigned"

    // Filter class-specific and student-specific records
    val myHomework = remember(homeworkList, student.className, student.section) {
        homeworkList.filter {
            SchoolRepository.matchesClassAndSection(
                it.className,
                it.section,
                "${student.className}-${student.section}"
            )
        }
    }
    val myAttendance = remember(attendanceList, student.studentId) {
        attendanceList.filter { it.studentId == student.studentId }
    }
    val myResults = remember(examResults, student.studentId) {
        examResults.filter { it.studentId == student.studentId }
    }
    val myFees = remember(feeRecords, student.studentId) {
        feeRecords.filter { it.studentId == student.studentId }
    }
    val myLeaves = remember(leaveRequests, student.studentId) {
        leaveRequests.filter { it.studentId == student.studentId }
    }
    val myDiary = remember(diaryEntries, student.className, student.section, student.studentId) {
        diaryEntries.filter { entry ->
            SchoolRepository.matchesClassAndSection(
                entry.className,
                entry.section,
                "${student.className}-${student.section}"
            ) && (entry.studentId.isBlank() || entry.studentId == student.studentId)
        }
    }

    var selectedBottomTab by remember { mutableIntStateOf(0) } // 0: Home, 1: Homework, 2: Fees, 3: Apply Leave
    var activeModal by remember { mutableStateOf(StudentModal.NONE) }
    var showLeaveDialog by remember { mutableStateOf(false) }
    var leaveFromDate by remember { mutableStateOf(SchoolRepository.todayDate()) }
    var leaveToDate by remember { mutableStateOf(SchoolRepository.todayDate()) }
    var leaveReason by remember { mutableStateOf("") }
    var leaveSubmitMsg by remember { mutableStateOf<String?>(null) }
    var fullScreenPhoto by remember { mutableStateOf<Pair<String, String>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.school_logo),
                            contentDescription = "Ideal Public School Logo",
                            modifier = Modifier
                                .size(40.dp)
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
                                text = "Bataganj, Digha, Patna-18",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { activeModal = StudentModal.PROFILE },
                        modifier = Modifier.testTag("student_profile_button")
                    ) {
                        Icon(
                            Icons.Default.AccountCircle,
                            contentDescription = "My Profile",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(
                        onClick = {
                            SchoolRepository.logout()
                            onLogout()
                        },
                        modifier = Modifier.testTag("student_logout_button")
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
                    selected = selectedBottomTab == 0,
                    onClick = { selectedBottomTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                    label = { Text("Home") },
                    modifier = Modifier.testTag("student_nav_home")
                )
                NavigationBarItem(
                    selected = selectedBottomTab == 1,
                    onClick = { selectedBottomTab = 1 },
                    icon = { Icon(Icons.Default.Book, contentDescription = "Homework") },
                    label = { Text("Homework") },
                    modifier = Modifier.testTag("student_nav_homework")
                )
                NavigationBarItem(
                    selected = selectedBottomTab == 2,
                    onClick = { selectedBottomTab = 2 },
                    icon = { Icon(Icons.Default.Payments, contentDescription = "Fees") },
                    label = { Text("Fees") },
                    modifier = Modifier.testTag("student_nav_fees")
                )
                NavigationBarItem(
                    selected = selectedBottomTab == 3,
                    onClick = { selectedBottomTab = 3 },
                    icon = { Icon(Icons.AutoMirrored.Filled.EventNote, contentDescription = "Apply Leave") },
                    label = { Text("Leave") },
                    modifier = Modifier.testTag("student_nav_leave")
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
            when (selectedBottomTab) {
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Student Identity Header Card
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                                    MaterialTheme.colorScheme.surface
                                                )
                                            )
                                        )
                                        .padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = student.name.take(1).uppercase(),
                                            style = MaterialTheme.typography.headlineMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = student.name.uppercase(),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Ideal Public School • Bataganj, Digha, Patna-18",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "${student.className} - ${student.section}  |  Adm No: ${student.admissionNumber}  |  Roll: ${student.rollNumber}",
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        // Dynamic Class Teacher Card for Logged-in Student's Class
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Default.SupervisorAccount,
                                                contentDescription = "Class Teacher",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Class Teacher (${student.className} - ${student.section})",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = classTeacherDisplay,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (classTeacher != null) {
                                            Text(
                                                text = "Subjects: ${classTeacher.assignedSubjects.joinToString(", ")}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Academics Section
                        item {
                            Text(
                                text = "Academics",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        item {
                            DashboardTileRow(
                                items = listOf(
                                    DashboardItem("Attendance", Icons.Default.CheckCircle) { activeModal = StudentModal.ATTENDANCE },
                                    DashboardItem("Homework", Icons.Default.Book) { selectedBottomTab = 1 },
                                    DashboardItem("Diary", Icons.AutoMirrored.Filled.MenuBook) { activeModal = StudentModal.DIARY },
                                    DashboardItem("Results", Icons.Default.Assessment) { activeModal = StudentModal.RESULTS }
                                )
                            )
                        }

                        // Services & Communication Section
                        item {
                            Text(
                                text = "School Services",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        item {
                            DashboardTileRow(
                                items = listOf(
                                    DashboardItem("Fees", Icons.Default.Payments) { selectedBottomTab = 2 },
                                    DashboardItem("Apply Leave", Icons.AutoMirrored.Filled.EventNote) { showLeaveDialog = true },
                                    DashboardItem("Notices", Icons.Default.Campaign) { activeModal = StudentModal.NOTICES },
                                    DashboardItem("Timetable", Icons.Default.CalendarToday) { activeModal = StudentModal.TIMETABLE }
                                )
                            )
                        }

                        // Latest Notice Preview
                        if (notices.isNotEmpty()) {
                            item {
                                val latest = notices.first()
                                Card(
                                    onClick = { activeModal = StudentModal.NOTICES },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.NotificationsActive,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Latest School Notice",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(latest.title, fontWeight = FontWeight.Bold)
                                        Text(latest.content, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // Homework Tab (View Only for Student's Class & Section)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "${student.className}-${student.section} Homework",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Assigned by your teachers (View Only)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        if (myHomework.isEmpty()) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("No homework assigned yet for ${student.className}-${student.section}.", textAlign = TextAlign.Center)
                                }
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(myHomework, key = { it.homeworkId }) { hw ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(hw.subject, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                                Text("Due: ${hw.submissionDate}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(hw.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(hw.description, style = MaterialTheme.typography.bodyMedium)
                                            AttachedPhotoThumbnail(
                                                photoBase64 = hw.photoBase64,
                                                label = hw.title,
                                                onClick = { fullScreenPhoto = "${hw.subject} • ${hw.title}" to hw.photoBase64 }
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text("Teacher: ${hw.teacherName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    // Fees Tab
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "Fee Details & Receipts",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        if (myFees.isEmpty()) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text("No fee dues found for ${student.name}.", modifier = Modifier.padding(20.dp))
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(myFees, key = { it.feeId }) { fee ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(fee.feeType, fontWeight = FontWeight.Bold)
                                                    Text("Due Date: ${fee.dueDate}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text("₹${fee.totalAmount.toInt()}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = if (fee.status == "PAID") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                                                    ) {
                                                        Text(
                                                            text = fee.status,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (fee.status == "PAID") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                                        )
                                                    }
                                                }
                                            }
                                            AttachedPhotoThumbnail(
                                                photoBase64 = fee.photoBase64,
                                                label = fee.feeType,
                                                onClick = { fullScreenPhoto = "${fee.feeType} Receipt" to fee.photoBase64 }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> {
                    // Apply Leave Tab
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Leave Applications",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "To: $classTeacherDisplay",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = { showLeaveDialog = true },
                                modifier = Modifier.testTag("new_leave_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Apply")
                            }
                        }

                        if (leaveSubmitMsg != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(leaveSubmitMsg!!, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    IconButton(onClick = { leaveSubmitMsg = null }) {
                                        Icon(Icons.Default.Close, contentDescription = "Dismiss")
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        if (myLeaves.isEmpty()) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Text("No leave applications submitted yet.", modifier = Modifier.padding(20.dp))
                            }
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(myLeaves, key = { it.leaveId }) { leave ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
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
                                                        text = leave.status,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text("Reason: ${leave.reason}", style = MaterialTheme.typography.bodyMedium)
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

    // Leave Application Dialog
    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text("Leave Application to $classTeacherDisplay") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Student: ${student.name} (${student.className}-${student.section})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = leaveFromDate,
                        onValueChange = { leaveFromDate = it },
                        label = { Text("From Date (DD-MM-YYYY)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = leaveToDate,
                        onValueChange = { leaveToDate = it },
                        label = { Text("To Date (DD-MM-YYYY)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = leaveReason,
                        onValueChange = { leaveReason = it },
                        label = { Text("Reason for Leave") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (leaveReason.isNotBlank()) {
                            SchoolRepository.submitLeaveRequest(
                                studentId = student.studentId,
                                studentName = student.name,
                                className = student.className,
                                section = student.section,
                                fromDate = leaveFromDate,
                                toDate = leaveToDate,
                                reason = leaveReason.trim()
                            )
                            leaveSubmitMsg = "Leave application sent to Class Teacher ($classTeacherDisplay)."
                            showLeaveDialog = false
                            selectedBottomTab = 3
                            leaveReason = ""
                        }
                    },
                    modifier = Modifier.testTag("submit_leave_button")
                ) {
                    Text("Send Application")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Detail Modals for Academics & Services
    when (activeModal) {
        StudentModal.ATTENDANCE -> {
            val presentDays = myAttendance.count { it.status == "PRESENT" }
            val totalDays = myAttendance.size.coerceAtLeast(1)
            val pct = (presentDays * 100) / totalDays
            AlertDialog(
                onDismissRequest = { activeModal = StudentModal.NONE },
                title = { Text("Attendance Record (${student.className}-${student.section})") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Attendance Percentage: $pct% ($presentDays / ${myAttendance.size} days recorded)", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        myAttendance.take(8).forEach { rec ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(rec.date, style = MaterialTheme.typography.bodySmall)
                                Text(rec.status, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { activeModal = StudentModal.NONE }) { Text("Close") } }
            )
        }
        StudentModal.DIARY -> {
            AlertDialog(
                onDismissRequest = { activeModal = StudentModal.NONE },
                title = { Text("Teacher Diary (${student.className}-${student.section})") },
                text = {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.heightIn(max = 360.dp)
                    ) {
                        if (myDiary.isEmpty()) {
                            item {
                                Text("No diary notes sent by your teachers yet.")
                            }
                        } else {
                            items(myDiary, key = { it.diaryId }) { entry ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(entry.title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                                            Text(
                                                text = if (entry.studentId.isBlank()) "Class" else "Personal",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(entry.message, style = MaterialTheme.typography.bodySmall)
                                        AttachedPhotoThumbnail(
                                            photoBase64 = entry.photoBase64,
                                            label = entry.title,
                                            onClick = { fullScreenPhoto = entry.title to entry.photoBase64 }
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("${entry.date} • ${entry.teacherName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { activeModal = StudentModal.NONE }) { Text("Close") } }
            )
        }
        StudentModal.RESULTS -> {
            AlertDialog(
                onDismissRequest = { activeModal = StudentModal.NONE },
                title = { Text("IDEAL PUBLIC SCHOOL • Marksheet") },
                text = {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.heightIn(max = 360.dp)
                    ) {
                        item {
                            Text("${student.name} (${student.className}-${student.section})", fontWeight = FontWeight.Bold)
                            Text("Adm No: ${student.admissionNumber} | Roll: ${student.rollNumber}", style = MaterialTheme.typography.bodySmall)
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        }
                        if (myResults.isEmpty()) {
                            item { Text("No exam results published yet.") }
                        } else {
                            items(myResults, key = { it.resultId }) { res ->
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${res.subject} (${res.examName})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                        Text("${res.obtainedMarks}/${res.maxMarks} (${res.grade})", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    }
                                    if (res.remarks.isNotBlank()) {
                                        Text("Remarks: ${res.remarks}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (res.teacherName.isNotBlank()) {
                                        Text("By: ${res.teacherName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    AttachedPhotoThumbnail(
                                        photoBase64 = res.photoBase64,
                                        label = "${res.examName} - ${res.subject}",
                                        onClick = { fullScreenPhoto = "${res.examName} • ${res.subject}" to res.photoBase64 }
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { activeModal = StudentModal.NONE }) { Text("Close") } }
            )
        }
        StudentModal.NOTICES -> {
            AlertDialog(
                onDismissRequest = { activeModal = StudentModal.NONE },
                title = { Text("School Notices") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        notices.forEach { n ->
                            Column {
                                Text(n.title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text("${n.date} • ${n.author}", style = MaterialTheme.typography.labelSmall)
                                Text(n.content, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { activeModal = StudentModal.NONE }) { Text("Close") } }
            )
        }
        StudentModal.PROFILE -> {
            AlertDialog(
                onDismissRequest = { activeModal = StudentModal.NONE },
                title = { Text("Student Profile") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Name: ${student.name}", fontWeight = FontWeight.Bold)
                        Text("Class: ${student.className} - ${student.section}")
                        Text("Class Teacher: $classTeacherDisplay")
                        Text("Admission No: ${student.admissionNumber}")
                        Text("Roll Number: ${student.rollNumber}")
                        Text("Father's Name: ${student.fatherName}")
                        Text("Mother's Name: ${student.motherName}")
                        Text("Mobile: ${student.mobileNumber}")
                        Text("Address: ${student.address}")
                    }
                },
                confirmButton = { TextButton(onClick = { activeModal = StudentModal.NONE }) { Text("Close") } }
            )
        }
        StudentModal.TIMETABLE -> {
            AlertDialog(
                onDismissRequest = { activeModal = StudentModal.NONE },
                title = { Text("${student.className}-${student.section} Timetable") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("08:00 AM - Assembly & Attendance ($classTeacherDisplay)", style = MaterialTheme.typography.bodySmall)
                        Text("08:30 AM - Mathematics", style = MaterialTheme.typography.bodySmall)
                        Text("09:15 AM - Science / Physics", style = MaterialTheme.typography.bodySmall)
                        Text("10:00 AM - English", style = MaterialTheme.typography.bodySmall)
                        Text("10:45 AM - Lunch Break", style = MaterialTheme.typography.bodySmall)
                        Text("11:15 AM - Social Science", style = MaterialTheme.typography.bodySmall)
                        Text("12:00 PM - Hindi / Computer", style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = { TextButton(onClick = { activeModal = StudentModal.NONE }) { Text("Close") } }
            )
        }
        StudentModal.FEES, StudentModal.NONE -> Unit
    }

    fullScreenPhoto?.let { (title, photo) ->
        FullScreenPhotoDialog(
            title = title,
            photoBase64 = photo,
            onDismiss = { fullScreenPhoto = null }
        )
    }
}

private data class DashboardItem(
    val title: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
private fun DashboardTileRow(items: List<DashboardItem>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEach { item ->
            Card(
                onClick = item.onClick,
                modifier = Modifier
                    .weight(1f)
                    .height(86.dp),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.title,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
            }
        }
    }
}
