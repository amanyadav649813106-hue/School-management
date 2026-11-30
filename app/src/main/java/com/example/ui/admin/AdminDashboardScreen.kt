package com.example.ui.admin

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.*
import com.example.ui.components.AttachedPhotoThumbnail
import com.example.ui.components.FullScreenPhotoDialog
import com.example.ui.components.PhotoPickerField
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(onLogout: () -> Unit) {
    val currentUser by SchoolRepository.currentUser.collectAsState()
    val students by SchoolRepository.students.collectAsState()
    val teachers by SchoolRepository.teachers.collectAsState()
    val leaveRequests by SchoolRepository.leaveRequests.collectAsState()
    val teacherLeaveRequests by SchoolRepository.teacherLeaveRequests.collectAsState()
    val fees by SchoolRepository.fees.collectAsState()
    val auditLogs by SchoolRepository.auditLogs.collectAsState()
    val isDefaultAdminPwd by SchoolRepository.isDefaultAdminPasswordActive.collectAsState()
    val lastSyncError by SchoolRepository.lastSyncError.collectAsState()

    if (currentUser?.role != UserRole.SUPER_ADMIN) {
        LaunchedEffect(currentUser?.role) {
            onLogout()
        }
        return
    }

    val adminName = currentUser?.name ?: "Super Admin"

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Overview, 1: Students, 2: Teachers, 3: Control, 4: Logs
    var feedbackBanner by remember { mutableStateOf<String?>(null) }
    var createdCredentialsDialogMsg by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val credentialKeyboardOptions = remember {
        KeyboardOptions(
            keyboardType = KeyboardType.Ascii,
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false
        )
    }

    // Create Student Dialog
    var showCreateStudentDialog by remember { mutableStateOf(false) }
    var stuLoginId by remember { mutableStateOf("") }
    var stuPassword by remember { mutableStateOf("") }
    var admNo by remember { mutableStateOf("") }
    var studentName by remember { mutableStateOf("") }
    var className by remember { mutableStateOf("Class 10") }
    var section by remember { mutableStateOf("A") }
    var fatherName by remember { mutableStateOf("") }
    var motherName by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("Bataganj, Digha, Patna-18") }
    var studentFormError by remember { mutableStateOf<String?>(null) }

    // Create Teacher Dialog
    var showCreateTeacherDialog by remember { mutableStateOf(false) }
    var tchLoginId by remember { mutableStateOf("") }
    var tchPassword by remember { mutableStateOf("") }
    var teacherName by remember { mutableStateOf("") }
    var teacherMobile by remember { mutableStateOf("") }
    var teacherClassOf by remember { mutableStateOf("Class 10-A") }
    var teacherSubjects by remember { mutableStateOf("Mathematics, Science") }
    var teacherFormError by remember { mutableStateOf<String?>(null) }

    // Create Parent Dialog
    var parentForStudent by remember { mutableStateOf<Student?>(null) }
    var parName by remember { mutableStateOf("") }
    var parLoginId by remember { mutableStateOf("") }
    var parPassword by remember { mutableStateOf("") }
    var parentFormError by remember { mutableStateOf<String?>(null) }

    // Custom Password Reset Dialog (works for Student & Teacher)
    var resetTargetLabel by remember { mutableStateOf<String?>(null) }
    var resetTargetLoginId by remember { mutableStateOf<String?>(null) }
    var newCustomPassword by remember { mutableStateOf("") }
    var resetError by remember { mutableStateOf<String?>(null) }

    // Assign Class Teacher Dialog
    var assignClassForTeacher by remember { mutableStateOf<Teacher?>(null) }
    var assignClassInput by remember { mutableStateOf("") }

    // Add Fee Dialog
    var feeForStudent by remember { mutableStateOf<Student?>(null) }
    var feeTypeInput by remember { mutableStateOf("Monthly Tuition Fee") }
    var feeAmountInput by remember { mutableStateOf("3500") }
    var feeDueDateInput by remember { mutableStateOf(SchoolRepository.todayDate()) }
    var feePhotoBase64 by remember { mutableStateOf("") }
    var fullScreenPhoto by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Publish Notice Dialog
    var showNoticeDialog by remember { mutableStateOf(false) }
    var noticeTitle by remember { mutableStateOf("") }
    var noticeContent by remember { mutableStateOf("") }

    // Change Admin Own Password Dialog (Super Admin only)
    var showChangeAdminPwdDialog by remember { mutableStateOf(false) }
    var adminCurrentPwd by remember { mutableStateOf("") }
    var adminNewPwd by remember { mutableStateOf("") }
    var adminConfirmPwd by remember { mutableStateOf("") }
    var adminPwdVisible by remember { mutableStateOf(false) }
    var adminPwdError by remember { mutableStateOf<String?>(null) }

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
                                text = "Bataganj, Digha, Patna-18 • Super Admin",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            adminCurrentPwd = ""
                            adminNewPwd = ""
                            adminConfirmPwd = ""
                            adminPwdError = null
                            showChangeAdminPwdDialog = true
                        },
                        modifier = Modifier.testTag("admin_change_password_icon")
                    ) {
                        Icon(
                            Icons.Default.Password,
                            contentDescription = "Change Admin Password",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    IconButton(
                        onClick = {
                            SchoolRepository.logout()
                            onLogout()
                        },
                        modifier = Modifier.testTag("admin_logout_button")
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
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = "Home") },
                    label = { Text("Home") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.School, contentDescription = "Students") },
                    label = { Text("Students") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.SupervisorAccount, contentDescription = "Teachers") },
                    label = { Text("Teachers") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.AdminPanelSettings, contentDescription = "Control") },
                    label = { Text("Control") }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.Security, contentDescription = "Logs") },
                    label = { Text("Logs") }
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

            if (feedbackBanner != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(feedbackBanner!!, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        IconButton(onClick = { feedbackBanner = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss")
                        }
                    }
                }
            }

            when (selectedTab) {
                0 -> {
                    val pendingLeaves = leaveRequests.count { it.status == "PENDING" } +
                        teacherLeaveRequests.count { it.status == "PENDING" }
                    val pendingFees = fees.count { it.status != "PAID" }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (isDefaultAdminPwd) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("admin_default_password_warning")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.Security,
                                                contentDescription = "Security Alert",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = "Security Alert: Change Default Admin Password",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                        Text(
                                            text = "You are currently using the default setup password. Change it to a strong private password before sharing the app with teachers or students.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Button(
                                            onClick = {
                                                adminCurrentPwd = ""
                                                adminNewPwd = ""
                                                adminConfirmPwd = ""
                                                adminPwdError = null
                                                showChangeAdminPwdDialog = true
                                            },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.error,
                                                contentColor = MaterialTheme.colorScheme.onError
                                            ),
                                            modifier = Modifier.testTag("admin_warning_change_password_button")
                                        ) {
                                            Text("Change Password Now")
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(16.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(20.dp)) {
                                    Text(
                                        text = "Welcome, $adminName",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        "Admin-Controlled Login Active: Only Students, Teachers, and Parents whose Login ID & Password you create here can log into the app.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                StatCard("Students", students.size.toString(), Icons.Default.School, modifier = Modifier.weight(1f))
                                StatCard("Teachers", teachers.size.toString(), Icons.Default.SupervisorAccount, modifier = Modifier.weight(1f))
                            }
                        }
                        item {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                StatCard("Pending Leaves", pendingLeaves.toString(), Icons.AutoMirrored.Filled.EventNote, modifier = Modifier.weight(1f))
                                StatCard("Pending Fees", pendingFees.toString(), Icons.Default.Payments, modifier = Modifier.weight(1f))
                            }
                        }
                        item {
                            Text("Create Accounts & Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        studentFormError = null
                                        showCreateStudentDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("admin_quick_create_student")
                                ) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Create Student ID & Password")
                                }
                                Button(
                                    onClick = {
                                        teacherFormError = null
                                        showCreateTeacherDialog = true
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                    modifier = Modifier.fillMaxWidth().testTag("admin_quick_create_teacher")
                                ) {
                                    Icon(Icons.Default.GroupAdd, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Create Teacher ID & Password")
                                }
                                OutlinedButton(
                                    onClick = { showNoticeDialog = true },
                                    modifier = Modifier.fillMaxWidth().testTag("admin_quick_publish_notice")
                                ) {
                                    Icon(Icons.Default.Campaign, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Publish School Notice")
                                }
                                OutlinedButton(
                                    onClick = {
                                        adminCurrentPwd = ""
                                        adminNewPwd = ""
                                        adminConfirmPwd = ""
                                        adminPwdError = null
                                        showChangeAdminPwdDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("admin_change_own_password_button")
                                ) {
                                    Icon(Icons.Default.LockReset, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Change Admin Password")
                                }
                            }
                        }
                    }
                }

                1 -> {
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
                            Text("Student Accounts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Button(
                                onClick = {
                                    studentFormError = null
                                    showCreateStudentDialog = true
                                },
                                modifier = Modifier.testTag("add_student_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add")
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Search name, class, admission no, login ID") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        val filteredStudents = students.filter {
                            it.name.contains(searchQuery, true) ||
                                it.admissionNumber.contains(searchQuery, true) ||
                                it.loginId.contains(searchQuery, true) ||
                                it.className.contains(searchQuery, true)
                        }

                        if (filteredStudents.isEmpty()) {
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
                                    Icon(Icons.Default.School, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("No student accounts yet.", fontWeight = FontWeight.Bold)
                                    Text(
                                        "Tap 'Add' to create a Student Login ID & Password. Only Admin-created students can log in.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(filteredStudents, key = { it.studentId }) { student ->
                                    val ct = SchoolRepository.getClassTeacherFor(student.className, student.section, teachers)
                                    StudentAccountCard(
                                        student = student,
                                        classTeacherName = ct?.name ?: "Unassigned",
                                        onStatusChange = { newStatus ->
                                            SchoolRepository.updateAccountStatus(adminName, student.loginId, newStatus)
                                            feedbackBanner = "${student.name} (${student.loginId}) status updated to $newStatus."
                                        },
                                        onResetPassword = {
                                            resetTargetLabel = "${student.name} (${student.loginId})"
                                            resetTargetLoginId = student.loginId
                                            newCustomPassword = ""
                                            resetError = null
                                        },
                                        onCreateParent = {
                                            parentForStudent = student
                                            parName = student.fatherName.ifBlank { "Parent of ${student.name}" }
                                            parLoginId = ""
                                            parPassword = ""
                                            parentFormError = null
                                        },
                                        onAddFee = {
                                            feeForStudent = student
                                            feeTypeInput = "Monthly Tuition Fee"
                                            feeAmountInput = "3500"
                                            feePhotoBase64 = ""
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                2 -> {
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
                            Text("Teachers & Class Mapping", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Button(
                                onClick = {
                                    teacherFormError = null
                                    showCreateTeacherDialog = true
                                },
                                modifier = Modifier.testTag("add_teacher_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add")
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        if (teachers.isEmpty()) {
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
                                    Icon(Icons.Default.SupervisorAccount, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text("No teacher accounts yet.", fontWeight = FontWeight.Bold)
                                    Text(
                                        "Tap 'Add' to create a Teacher Login ID & Password and assign their Class (e.g., Class 10-A).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(teachers, key = { it.teacherId }) { teacher ->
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
                                                    Text(teacher.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                                    Text("Login ID: ${teacher.loginId} • ${teacher.mobileNumber}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                                    Text("Class Teacher Of: ${teacher.classTeacherOf ?: "None"}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                                    Text("Subjects: ${teacher.assignedSubjects.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (teacher.status == AccountStatus.ACTIVE) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                                                ) {
                                                    Text(teacher.status.name, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Button(
                                                    onClick = {
                                                        assignClassForTeacher = teacher
                                                        assignClassInput = teacher.classTeacherOf ?: "Class 10-A"
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                                ) {
                                                    Text("Assign Class", fontSize = 11.sp)
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        resetTargetLabel = "${teacher.name} (${teacher.loginId})"
                                                        resetTargetLoginId = teacher.loginId
                                                        newCustomPassword = ""
                                                        resetError = null
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    contentPadding = PaddingValues(horizontal = 4.dp)
                                                ) {
                                                    Text("Set Pwd", fontSize = 11.sp)
                                                }
                                                if (teacher.status == AccountStatus.ACTIVE) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            SchoolRepository.updateAccountStatus(adminName, teacher.loginId, AccountStatus.BLOCKED)
                                                            feedbackBanner = "Blocked teacher ${teacher.name} (${teacher.loginId})."
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                                    ) {
                                                        Text("Block", fontSize = 11.sp)
                                                    }
                                                } else {
                                                    Button(
                                                        onClick = {
                                                            SchoolRepository.updateAccountStatus(adminName, teacher.loginId, AccountStatus.ACTIVE)
                                                            feedbackBanner = "Activated teacher ${teacher.name} (${teacher.loginId})."
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                        contentPadding = PaddingValues(horizontal = 4.dp)
                                                    ) {
                                                        Text("Activate", fontSize = 11.sp)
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

                3 -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Leaves, Fees & Notices", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Button(onClick = { showNoticeDialog = true }) {
                                    Text("Notice +")
                                }
                            }
                        }

                        item {
                            Text("Teacher Leave Applications", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        if (teacherLeaveRequests.isEmpty()) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Text("No teacher leave applications submitted yet.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        } else {
                            items(teacherLeaveRequests, key = { it.leaveId }) { tLeave ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(
                                                text = "${tLeave.teacherName} (${tLeave.teacherLoginId})",
                                                fontWeight = FontWeight.Bold
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = when (tLeave.status) {
                                                    "APPROVED" -> MaterialTheme.colorScheme.primaryContainer
                                                    "REJECTED" -> MaterialTheme.colorScheme.errorContainer
                                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                                }
                                            ) {
                                                Text(
                                                    text = tLeave.status,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        if (tLeave.classTeacherOf.isNotBlank()) {
                                            Text("Class Teacher: ${tLeave.classTeacherOf}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text("${tLeave.fromDate} → ${tLeave.toDate} • ${tLeave.reason}", style = MaterialTheme.typography.bodySmall)
                                        if (tLeave.status == "PENDING") {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(
                                                    onClick = {
                                                        SchoolRepository.updateTeacherLeaveStatus(tLeave.leaveId, "APPROVED", adminName)
                                                        feedbackBanner = "Approved leave for ${tLeave.teacherName}."
                                                    },
                                                    modifier = Modifier.weight(1f).testTag("admin_approve_teacher_leave_${tLeave.leaveId}")
                                                ) {
                                                    Text("Approve")
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        SchoolRepository.updateTeacherLeaveStatus(tLeave.leaveId, "REJECTED", adminName)
                                                        feedbackBanner = "Rejected leave for ${tLeave.teacherName}."
                                                    },
                                                    modifier = Modifier.weight(1f).testTag("admin_reject_teacher_leave_${tLeave.leaveId}")
                                                ) {
                                                    Text("Reject")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Student Leave Applications", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        if (leaveRequests.isEmpty()) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Text("No leave applications submitted yet.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        } else {
                            items(leaveRequests, key = { it.leaveId }) { leave ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("${leave.studentName} (${leave.className}-${leave.section})", fontWeight = FontWeight.Bold)
                                            Text(leave.status, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                                        }
                                        Text("${leave.fromDate} → ${leave.toDate} • ${leave.reason}", style = MaterialTheme.typography.bodySmall)
                                        if (leave.status == "PENDING") {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { SchoolRepository.updateLeaveStatus(leave.leaveId, "APPROVED", adminName) }, modifier = Modifier.weight(1f)) {
                                                    Text("Approve")
                                                }
                                                OutlinedButton(onClick = { SchoolRepository.updateLeaveStatus(leave.leaveId, "REJECTED", adminName) }, modifier = Modifier.weight(1f)) {
                                                    Text("Reject")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Fee Records", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        if (fees.isEmpty()) {
                            item {
                                Card(modifier = Modifier.fillMaxWidth()) {
                                    Text("No fee records yet. Use 'Add Fee' on any student card to assign fees.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        } else {
                            items(fees, key = { it.feeId }) { fee ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("${fee.studentName} (${fee.className})", fontWeight = FontWeight.Bold)
                                                Text("${fee.feeType} • ₹${fee.totalAmount.toInt()}", style = MaterialTheme.typography.bodySmall)
                                            }
                                            if (fee.status != "PAID") {
                                                Button(onClick = {
                                                    SchoolRepository.updateFeeStatus(adminName, fee.feeId, true)
                                                    feedbackBanner = "Marked ${fee.feeType} for ${fee.studentName} as PAID."
                                                }) {
                                                    Text("Mark Paid", fontSize = 12.sp)
                                                }
                                            } else {
                                                Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                                    Text("PAID", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                        AttachedPhotoThumbnail(
                                            photoBase64 = fee.photoBase64,
                                            label = "${fee.studentName} - ${fee.feeType}",
                                            onClick = { fullScreenPhoto = "${fee.studentName} • ${fee.feeType}" to fee.photoBase64 }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                4 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Text("Security & Admin Audit Logs", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(12.dp))
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(auditLogs, key = { it.logId }) { log ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(log.action, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                            Text(
                                                SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(log.timestamp)),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Actor: ${log.performedBy} | Target: ${log.targetUser}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                        Text(log.details, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Student Account Dialog (Admin manually enters Login ID & Password)
    if (showCreateStudentDialog) {
        AlertDialog(
            onDismissRequest = { showCreateStudentDialog = false },
            title = { Text("Create Student ID & Password") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (studentFormError != null) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = studentFormError!!,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = stuLoginId,
                                onValueChange = { stuLoginId = it; studentFormError = null },
                                label = { Text("Set Student Login ID *") },
                                placeholder = { Text("e.g. STU101") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                keyboardOptions = credentialKeyboardOptions
                            )
                            TextButton(onClick = { stuLoginId = SchoolRepository.suggestStudentLoginId() }) {
                                Text("Auto")
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = stuPassword,
                                onValueChange = { stuPassword = it; studentFormError = null },
                                label = { Text("Set Password *") },
                                placeholder = { Text("Min 4 chars") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                keyboardOptions = credentialKeyboardOptions
                            )
                            TextButton(onClick = { stuPassword = SchoolRepository.suggestPassword() }) {
                                Text("Auto")
                            }
                        }
                    }
                    item { OutlinedTextField(value = studentName, onValueChange = { studentName = it; studentFormError = null }, label = { Text("Student Full Name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                    item { OutlinedTextField(value = admNo, onValueChange = { admNo = it; studentFormError = null }, label = { Text("Admission Number (optional)") }, placeholder = { Text("Auto-generated if blank") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = className, onValueChange = { className = it }, label = { Text("Class") }, modifier = Modifier.weight(1.4f), singleLine = true)
                            OutlinedTextField(value = section, onValueChange = { section = it }, label = { Text("Sec") }, modifier = Modifier.weight(0.8f), singleLine = true)
                        }
                    }
                    item { OutlinedTextField(value = fatherName, onValueChange = { fatherName = it }, label = { Text("Father's Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                    item { OutlinedTextField(value = motherName, onValueChange = { motherName = it }, label = { Text("Mother's Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                    item { OutlinedTextField(value = mobile, onValueChange = { mobile = it }, label = { Text("Mobile Number") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                    item { OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val result = SchoolRepository.createStudentAccount(
                            adminName = adminName,
                            customLoginId = stuLoginId,
                            customPassword = stuPassword,
                            admissionNo = admNo,
                            name = studentName,
                            className = className,
                            section = section,
                            fatherName = fatherName,
                            motherName = motherName,
                            mobile = mobile,
                            address = address
                        )
                        if (result.first) {
                            feedbackBanner = result.second
                            createdCredentialsDialogMsg = result.second
                            showCreateStudentDialog = false
                            stuLoginId = ""
                            stuPassword = ""
                            admNo = ""
                            studentName = ""
                            fatherName = ""
                            motherName = ""
                            mobile = ""
                            studentFormError = null
                        } else {
                            studentFormError = result.second
                        }
                    },
                    modifier = Modifier.testTag("confirm_create_student")
                ) {
                    Text("Create Student")
                }
            },
            dismissButton = { TextButton(onClick = { showCreateStudentDialog = false }) { Text("Cancel") } }
        )
    }

    // Create Teacher Account Dialog (Admin manually enters Login ID & Password)
    if (showCreateTeacherDialog) {
        AlertDialog(
            onDismissRequest = { showCreateTeacherDialog = false },
            title = { Text("Create Teacher ID & Password") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (teacherFormError != null) {
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = teacherFormError!!,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = tchLoginId,
                                onValueChange = { tchLoginId = it; teacherFormError = null },
                                label = { Text("Set Teacher Login ID *") },
                                placeholder = { Text("e.g. TCH101") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                keyboardOptions = credentialKeyboardOptions
                            )
                            TextButton(onClick = { tchLoginId = SchoolRepository.suggestTeacherLoginId() }) {
                                Text("Auto")
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = tchPassword,
                                onValueChange = { tchPassword = it; teacherFormError = null },
                                label = { Text("Set Password *") },
                                placeholder = { Text("Min 4 chars") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                keyboardOptions = credentialKeyboardOptions
                            )
                            TextButton(onClick = { tchPassword = SchoolRepository.suggestPassword() }) {
                                Text("Auto")
                            }
                        }
                    }
                    item { OutlinedTextField(value = teacherName, onValueChange = { teacherName = it; teacherFormError = null }, label = { Text("Teacher Full Name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                    item { OutlinedTextField(value = teacherMobile, onValueChange = { teacherMobile = it }, label = { Text("Mobile Number") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                    item { OutlinedTextField(value = teacherClassOf, onValueChange = { teacherClassOf = it }, label = { Text("Class Teacher Of (e.g. Class 10-A)") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                    item { OutlinedTextField(value = teacherSubjects, onValueChange = { teacherSubjects = it }, label = { Text("Subjects (comma-separated)") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val result = SchoolRepository.createTeacherAccount(
                            adminName = adminName,
                            customLoginId = tchLoginId,
                            customPassword = tchPassword,
                            name = teacherName,
                            mobile = teacherMobile,
                            classTeacherOf = teacherClassOf,
                            subjects = teacherSubjects
                        )
                        if (result.first) {
                            feedbackBanner = result.second
                            createdCredentialsDialogMsg = result.second
                            showCreateTeacherDialog = false
                            tchLoginId = ""
                            tchPassword = ""
                            teacherName = ""
                            teacherMobile = ""
                            teacherFormError = null
                        } else {
                            teacherFormError = result.second
                        }
                    },
                    modifier = Modifier.testTag("confirm_create_teacher")
                ) {
                    Text("Create Teacher")
                }
            },
            dismissButton = { TextButton(onClick = { showCreateTeacherDialog = false }) { Text("Cancel") } }
        )
    }

    // Create Parent Account Dialog
    parentForStudent?.let { stu ->
        AlertDialog(
            onDismissRequest = { parentForStudent = null },
            title = { Text("Create Parent Login for ${stu.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (parentFormError != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = parentFormError!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    OutlinedTextField(value = parName, onValueChange = { parName = it }, label = { Text("Parent Name *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = parLoginId,
                            onValueChange = { parLoginId = it; parentFormError = null },
                            label = { Text("Parent Login ID *") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = credentialKeyboardOptions
                        )
                        TextButton(onClick = { parLoginId = SchoolRepository.suggestParentLoginId() }) { Text("Auto") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = parPassword,
                            onValueChange = { parPassword = it; parentFormError = null },
                            label = { Text("Set Password *") },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            keyboardOptions = credentialKeyboardOptions
                        )
                        TextButton(onClick = { parPassword = SchoolRepository.suggestPassword() }) { Text("Auto") }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val res = SchoolRepository.createParentAccount(adminName, stu.studentId, parName, parLoginId, parPassword)
                    if (res.first) {
                        feedbackBanner = res.second
                        createdCredentialsDialogMsg = res.second
                        parentForStudent = null
                    } else {
                        parentFormError = res.second
                    }
                }) {
                    Text("Create Parent")
                }
            },
            dismissButton = { TextButton(onClick = { parentForStudent = null }) { Text("Cancel") } }
        )
    }

    // Custom Password Reset Dialog
    if (resetTargetLoginId != null) {
        AlertDialog(
            onDismissRequest = { resetTargetLoginId = null },
            title = { Text("Set New Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (resetError != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = resetError!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Text("Account: ${resetTargetLabel ?: resetTargetLoginId}", fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = newCustomPassword,
                            onValueChange = { newCustomPassword = it; resetError = null },
                            label = { Text("New Password *") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            keyboardOptions = credentialKeyboardOptions
                        )
                        TextButton(onClick = { newCustomPassword = SchoolRepository.suggestPassword() }) { Text("Auto") }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val res = SchoolRepository.resetPassword(adminName, resetTargetLoginId!!, newCustomPassword)
                    if (res.first) {
                        feedbackBanner = res.second
                        createdCredentialsDialogMsg = res.second
                        resetTargetLoginId = null
                    } else {
                        resetError = res.second
                    }
                }) {
                    Text("Save Password")
                }
            },
            dismissButton = { TextButton(onClick = { resetTargetLoginId = null }) { Text("Cancel") } }
        )
    }

    // Confirmation Dialog showing exact saved Login ID & Password
    if (createdCredentialsDialogMsg != null) {
        AlertDialog(
            onDismissRequest = { createdCredentialsDialogMsg = null },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Credentials Saved", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = createdCredentialsDialogMsg!!,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    Text(
                        text = "Use this exact Login ID and Password on the Login screen (Password is case-sensitive).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { createdCredentialsDialogMsg = null },
                    modifier = Modifier.testTag("dismiss_credentials_dialog")
                ) {
                    Text("OK")
                }
            }
        )
    }

    // Assign Class Teacher Dialog
    assignClassForTeacher?.let { teacher ->
        AlertDialog(
            onDismissRequest = { assignClassForTeacher = null },
            title = { Text("Assign Class Teacher") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Teacher: ${teacher.name}", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = assignClassInput,
                        onValueChange = { assignClassInput = it },
                        label = { Text("Class & Section (e.g. Class 10-A)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (assignClassInput.isNotBlank()) {
                        SchoolRepository.assignClassTeacher(adminName, teacher.teacherId, assignClassInput)
                        feedbackBanner = "${teacher.name} is now Class Teacher of $assignClassInput."
                        assignClassForTeacher = null
                    }
                }) {
                    Text("Save Assignment")
                }
            },
            dismissButton = { TextButton(onClick = { assignClassForTeacher = null }) { Text("Cancel") } }
        )
    }

    // Add Fee Dialog
    feeForStudent?.let { stu ->
        AlertDialog(
            onDismissRequest = { feeForStudent = null },
            title = { Text("Add Fee for ${stu.name}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(value = feeTypeInput, onValueChange = { feeTypeInput = it }, label = { Text("Fee Type") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = feeAmountInput, onValueChange = { feeAmountInput = it }, label = { Text("Amount (₹)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = feeDueDateInput, onValueChange = { feeDueDateInput = it }, label = { Text("Due Date (DD-MM-YYYY)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    PhotoPickerField(
                        photoBase64 = feePhotoBase64,
                        label = "Attach Fee Receipt / Slip Photo",
                        testTagPrefix = "fee_photo_picker",
                        onPhotoChanged = { feePhotoBase64 = it }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = feeAmountInput.toDoubleOrNull()
                    if (feeTypeInput.isNotBlank() && amt != null && amt > 0) {
                        SchoolRepository.addFeeRecord(
                            adminName = adminName,
                            student = stu,
                            feeType = feeTypeInput,
                            amount = amt,
                            dueDate = feeDueDateInput,
                            photoBase64 = feePhotoBase64
                        )
                        feedbackBanner = "Added ₹${amt.toInt()} (${feeTypeInput}) for ${stu.name}."
                        feeForStudent = null
                        feePhotoBase64 = ""
                    }
                }) {
                    Text("Add Fee")
                }
            },
            dismissButton = { TextButton(onClick = { feeForStudent = null }) { Text("Cancel") } }
        )
    }

    // Publish Notice Dialog
    if (showNoticeDialog) {
        AlertDialog(
            onDismissRequest = { showNoticeDialog = false },
            title = { Text("Publish School Notice") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = noticeTitle, onValueChange = { noticeTitle = it }, label = { Text("Notice Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = noticeContent, onValueChange = { noticeContent = it }, label = { Text("Notice Message") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (noticeTitle.isNotBlank() && noticeContent.isNotBlank()) {
                        SchoolRepository.addNotice(adminName, noticeTitle.trim(), noticeContent.trim())
                        feedbackBanner = "Notice published: $noticeTitle"
                        showNoticeDialog = false
                        noticeTitle = ""
                        noticeContent = ""
                    }
                }) {
                    Text("Publish")
                }
            },
            dismissButton = { TextButton(onClick = { showNoticeDialog = false }) { Text("Cancel") } }
        )
    }

    // Change Admin Own Password Dialog (Only Super Admin has access)
    if (showChangeAdminPwdDialog) {
        val pwdVisual = if (adminPwdVisible) VisualTransformation.None else PasswordVisualTransformation()
        val pwdKeyboard = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false
        )
        AlertDialog(
            onDismissRequest = { showChangeAdminPwdDialog = false },
            icon = { Icon(Icons.Default.LockReset, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Change Admin Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (adminPwdError != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = adminPwdError!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = adminCurrentPwd,
                        onValueChange = { adminCurrentPwd = it; adminPwdError = null },
                        label = { Text("Current Password *") },
                        singleLine = true,
                        visualTransformation = pwdVisual,
                        keyboardOptions = pwdKeyboard,
                        trailingIcon = {
                            IconButton(onClick = { adminPwdVisible = !adminPwdVisible }) {
                                Icon(
                                    imageVector = if (adminPwdVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (adminPwdVisible) "Hide passwords" else "Show passwords"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("admin_current_pwd_input")
                    )
                    OutlinedTextField(
                        value = adminNewPwd,
                        onValueChange = { adminNewPwd = it; adminPwdError = null },
                        label = { Text("New Password *") },
                        placeholder = { Text("Min 4 characters") },
                        singleLine = true,
                        visualTransformation = pwdVisual,
                        keyboardOptions = pwdKeyboard,
                        modifier = Modifier.fillMaxWidth().testTag("admin_new_pwd_input")
                    )
                    OutlinedTextField(
                        value = adminConfirmPwd,
                        onValueChange = { adminConfirmPwd = it; adminPwdError = null },
                        label = { Text("Confirm New Password *") },
                        singleLine = true,
                        visualTransformation = pwdVisual,
                        keyboardOptions = pwdKeyboard,
                        modifier = Modifier.fillMaxWidth().testTag("admin_confirm_pwd_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (adminNewPwd.trim() != adminConfirmPwd.trim()) {
                            adminPwdError = "New password and confirm password do not match."
                            return@Button
                        }
                        val res = SchoolRepository.changeAdminPassword(adminCurrentPwd, adminNewPwd)
                        if (res.first) {
                            feedbackBanner = res.second
                            createdCredentialsDialogMsg = res.second
                            showChangeAdminPwdDialog = false
                            adminCurrentPwd = ""
                            adminNewPwd = ""
                            adminConfirmPwd = ""
                            adminPwdError = null
                        } else {
                            adminPwdError = res.second
                        }
                    },
                    modifier = Modifier.testTag("confirm_change_admin_password")
                ) {
                    Text("Update Password")
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangeAdminPwdDialog = false }) { Text("Cancel") }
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

@Composable
fun StatCard(title: String, value: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
fun StudentAccountCard(
    student: Student,
    classTeacherName: String,
    onStatusChange: (AccountStatus) -> Unit,
    onResetPassword: () -> Unit,
    onCreateParent: () -> Unit,
    onAddFee: () -> Unit
) {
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
                    Text(student.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Adm No: ${student.admissionNumber} | ${student.className}-${student.section}", style = MaterialTheme.typography.bodySmall)
                    Text("Class Teacher: $classTeacherName", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Login ID: ${student.loginId}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = when (student.status) {
                        AccountStatus.ACTIVE -> MaterialTheme.colorScheme.primaryContainer
                        AccountStatus.INACTIVE -> MaterialTheme.colorScheme.surfaceVariant
                        else -> MaterialTheme.colorScheme.errorContainer
                    }
                ) {
                    Text(
                        text = student.status.name,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(onClick = onResetPassword, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text("Set Pwd", fontSize = 11.sp)
                }
                if (student.status == AccountStatus.ACTIVE) {
                    Button(
                        onClick = { onStatusChange(AccountStatus.BLOCKED) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("Block", fontSize = 11.sp)
                    }
                } else {
                    Button(
                        onClick = { onStatusChange(AccountStatus.ACTIVE) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        Text("Activate", fontSize = 11.sp)
                    }
                }
                OutlinedButton(
                    onClick = { onStatusChange(AccountStatus.SUSPENDED) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp)
                ) {
                    Text("Suspend", fontSize = 11.sp)
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(onClick = onCreateParent, modifier = Modifier.weight(1f)) {
                    Text("Create Parent ID", fontSize = 11.sp)
                }
                TextButton(onClick = onAddFee, modifier = Modifier.weight(1f)) {
                    Text("Add Fee", fontSize = 11.sp)
                }
            }
        }
    }
}
