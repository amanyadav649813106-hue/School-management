package com.example.ui.parent

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SchoolRepository
import com.example.data.UserRole
import com.example.ui.components.AttachedPhotoThumbnail
import com.example.ui.components.FullScreenPhotoDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParentDashboardScreen(onLogout: () -> Unit) {
    val currentUser by SchoolRepository.currentUser.collectAsState()
    val students by SchoolRepository.students.collectAsState()
    val teachers by SchoolRepository.teachers.collectAsState()
    val attendance by SchoolRepository.attendance.collectAsState()
    val examResults by SchoolRepository.exams.collectAsState()
    val diaryEntries by SchoolRepository.diaryEntries.collectAsState()
    val feeRecords by SchoolRepository.fees.collectAsState()
    val scope = rememberCoroutineScope()

    if (currentUser?.role != UserRole.PARENT) {
        LaunchedEffect(currentUser?.role) {
            onLogout()
        }
        return
    }

    // Strict isolation: ONLY resolve the student explicitly linked to this Parent account
    val child = students.find {
        !currentUser?.linkedStudentId.isNullOrBlank() && it.studentId == currentUser?.linkedStudentId
    }
    if (child == null) {
        var isRetrying by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text("Loading Ward Profile...", fontWeight = FontWeight.SemiBold)
                    Button(
                        enabled = !isRetrying,
                        onClick = {
                            isRetrying = true
                            scope.launch {
                                SchoolRepository.retryActiveUserProfileSync()
                                isRetrying = false
                            }
                        },
                        modifier = Modifier.testTag("parent_retry_sync_button")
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
    val classTeacher = remember(child.className, child.section, teachers) {
        SchoolRepository.getClassTeacherFor(child.className, child.section, teachers)
    }
    val childAttendance = remember(attendance, child.studentId) {
        attendance.filter { it.studentId == child.studentId }
    }
    val childResults = remember(examResults, child.studentId) {
        examResults.filter { it.studentId == child.studentId }
    }
    val childDiary = remember(diaryEntries, child.className, child.section, child.studentId) {
        diaryEntries.filter { entry ->
            SchoolRepository.matchesClassAndSection(entry.className, entry.section, "${child.className}-${child.section}") &&
                (entry.studentId.isBlank() || entry.studentId == child.studentId)
        }
    }
    val childFees = remember(feeRecords, child.studentId) {
        feeRecords.filter { it.studentId == child.studentId }
    }

    val presentDays = childAttendance.count { it.status == "PRESENT" }
    val attPct = if (childAttendance.isEmpty()) 100 else (presentDays * 100) / childAttendance.size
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
                                text = "Bataganj, Digha, Patna-18 • Parent Portal",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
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
                        modifier = Modifier.testTag("parent_logout_button")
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
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "Welcome, ${currentUser?.name ?: "Parent"}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Ward: ${child.name} (${child.className}-${child.section})", fontWeight = FontWeight.SemiBold)
                        Text("Admission No: ${child.admissionNumber} | Roll: ${child.rollNumber}", style = MaterialTheme.typography.bodySmall)
                        Text("Class Teacher: ${classTeacher?.name ?: "Not Assigned"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Attendance Summary", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Overall Attendance: $attPct% ($presentDays / ${childAttendance.size} recorded days)")
                    }
                }
            }

            item {
                Text("Teacher Diary Notes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            if (childDiary.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Text("No diary notes sent yet.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                items(childDiary, key = { it.diaryId }) { entry ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(entry.title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(entry.message, style = MaterialTheme.typography.bodySmall)
                            AttachedPhotoThumbnail(
                                photoBase64 = entry.photoBase64,
                                label = entry.title,
                                onClick = { fullScreenPhoto = entry.title to entry.photoBase64 }
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("${entry.date} • By ${entry.teacherName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                Text("Examination Results", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }

            items(childResults, key = { it.resultId }) { res ->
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
                            Column {
                                Text(res.subject, fontWeight = FontWeight.Bold)
                                Text(res.examName, style = MaterialTheme.typography.bodySmall)
                            }
                            Text("${res.obtainedMarks}/${res.maxMarks} (${res.grade})", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        if (res.remarks.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Remarks: ${res.remarks}", style = MaterialTheme.typography.bodySmall)
                        }
                        AttachedPhotoThumbnail(
                            photoBase64 = res.photoBase64,
                            label = "${res.examName} - ${res.subject}",
                            onClick = { fullScreenPhoto = "${res.examName} • ${res.subject}" to res.photoBase64 }
                        )
                    }
                }
            }

            item {
                Text("Fee Status & Receipts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }

            items(childFees, key = { it.feeId }) { fee ->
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
                            Column {
                                Text(fee.feeType, fontWeight = FontWeight.Bold)
                                Text("Due Date: ${fee.dueDate}", style = MaterialTheme.typography.bodySmall)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("₹${fee.totalAmount.toInt()}", fontWeight = FontWeight.Bold)
                                Text(
                                    text = fee.status,
                                    color = if (fee.status == "PAID") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall
                                )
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

    fullScreenPhoto?.let { (title, photo) ->
        FullScreenPhotoDialog(
            title = title,
            photoBase64 = photo,
            onDismiss = { fullScreenPhoto = null }
        )
    }
}
