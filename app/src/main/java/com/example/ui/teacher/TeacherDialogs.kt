package com.example.ui.teacher

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.SchoolRepository
import com.example.data.Student
import com.example.ui.components.PhotoPickerField

@Composable
fun AssignHomeworkDialog(
    selectedClass: String,
    defaultSubject: String,
    teacherName: String,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    var hwTitle by remember { mutableStateOf("") }
    var hwSubject by remember { mutableStateOf(defaultSubject) }
    var hwDescription by remember { mutableStateOf("") }
    var hwDueDate by remember { mutableStateOf(SchoolRepository.todayDate()) }
    var hwPhotoBase64 by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val classParts = selectedClass.split("-")
    val targetClassName = classParts.firstOrNull()?.trim()?.ifBlank { "Class 10" } ?: "Class 10"
    val targetSection = classParts.getOrNull(1)?.trim()?.ifBlank { "A" } ?: "A"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign Homework ($selectedClass)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (formError != null) {
                    Text(formError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = hwTitle,
                    onValueChange = { hwTitle = it; formError = null },
                    label = { Text("Homework Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("hw_title_input")
                )
                OutlinedTextField(
                    value = hwSubject,
                    onValueChange = { hwSubject = it },
                    label = { Text("Subject") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = hwDescription,
                    onValueChange = { hwDescription = it },
                    label = { Text("Description / Questions") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = hwDueDate,
                    onValueChange = { hwDueDate = it },
                    label = { Text("Due Date (DD-MM-YYYY)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                PhotoPickerField(
                    photoBase64 = hwPhotoBase64,
                    label = "Attach Homework Photo",
                    testTagPrefix = "homework_photo_picker",
                    onPhotoChanged = { hwPhotoBase64 = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (hwTitle.isBlank()) {
                        formError = "Please enter homework title."
                        return@Button
                    }
                    SchoolRepository.addHomework(
                        teacherName = teacherName,
                        className = targetClassName,
                        section = targetSection,
                        subject = hwSubject.trim(),
                        title = hwTitle.trim(),
                        description = hwDescription.trim(),
                        submissionDate = hwDueDate.trim(),
                        photoBase64 = hwPhotoBase64
                    )
                    onSaved("Homework published to $selectedClass.")
                },
                modifier = Modifier.testTag("publish_homework_button")
            ) {
                Text("Publish")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SendDiaryDialog(
    selectedClass: String,
    classStudents: List<Student>,
    teacherName: String,
    onDismiss: () -> Unit,
    onSent: (String) -> Unit
) {
    var selectedStudent by remember { mutableStateOf<Student?>(null) } // null = Whole Class
    var title by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var diaryPhotoBase64 by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val classParts = selectedClass.split("-")
    val targetClassName = classParts.firstOrNull()?.trim()?.ifBlank { "Class 10" } ?: "Class 10"
    val targetSection = classParts.getOrNull(1)?.trim()?.ifBlank { "A" } ?: "A"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send School Diary ($selectedClass)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (formError != null) {
                    Text(formError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Text("Send To:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedStudent == null,
                            onClick = { selectedStudent = null },
                            label = { Text("All Students") }
                        )
                    }
                    items(classStudents, key = { it.studentId }) { stu ->
                        FilterChip(
                            selected = selectedStudent?.studentId == stu.studentId,
                            onClick = { selectedStudent = stu },
                            label = { Text(stu.name) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; formError = null },
                    label = { Text("Diary Subject / Heading *") },
                    placeholder = { Text("e.g. Daily Class Note / PTM Reminder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("diary_title_input")
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it; formError = null },
                    label = { Text("Diary Message *") },
                    placeholder = { Text("Write note for student / parents...") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("diary_message_input")
                )
                PhotoPickerField(
                    photoBase64 = diaryPhotoBase64,
                    label = "Attach Diary Page Photo",
                    testTagPrefix = "diary_photo_picker",
                    onPhotoChanged = { diaryPhotoBase64 = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val (ok, msg) = SchoolRepository.addDiaryEntry(
                        teacherName = teacherName,
                        className = targetClassName,
                        section = targetSection,
                        studentId = selectedStudent?.studentId ?: "",
                        studentName = selectedStudent?.name ?: "All Students",
                        title = title,
                        message = message,
                        photoBase64 = diaryPhotoBase64
                    )
                    if (ok) {
                        onSent(msg)
                    } else {
                        formError = msg
                    }
                },
                modifier = Modifier.testTag("confirm_send_diary_button")
            ) {
                Text("Send Diary")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SendExamResultDialog(
    selectedClass: String,
    classStudents: List<Student>,
    defaultSubject: String,
    teacherName: String,
    onDismiss: () -> Unit,
    onSent: (String) -> Unit
) {
    var selectedStudent by remember(classStudents) { mutableStateOf(classStudents.firstOrNull()) }
    var examName by remember { mutableStateOf("Unit Test 1") }
    var subject by remember { mutableStateOf(defaultSubject) }
    var maxMarksText by remember { mutableStateOf("100") }
    var obtainedMarksText by remember { mutableStateOf("") }
    var remarks by remember { mutableStateOf("") }
    var resultPhotoBase64 by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    val parsedMax = maxMarksText.trim().toIntOrNull() ?: 0
    val parsedObtained = obtainedMarksText.trim().toIntOrNull()
    val previewGrade = if (parsedMax > 0 && parsedObtained != null && parsedObtained in 0..parsedMax) {
        val pct = (parsedObtained * 100) / parsedMax
        "${SchoolRepository.calculateGrade(parsedObtained, parsedMax)} ($pct%)"
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send Exam Result ($selectedClass)") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (formError != null) {
                    item {
                        Text(formError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (classStudents.isEmpty()) {
                    item {
                        Text("No students found in $selectedClass. Ask Admin to add students to this class first.")
                    }
                } else {
                    item {
                        Text("Select Student *", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(4.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(classStudents, key = { it.studentId }) { stu ->
                                FilterChip(
                                    selected = selectedStudent?.studentId == stu.studentId,
                                    onClick = { selectedStudent = stu; formError = null },
                                    label = { Text("${stu.rollNumber}. ${stu.name}") }
                                )
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = examName,
                            onValueChange = { examName = it; formError = null },
                            label = { Text("Exam Name *") },
                            placeholder = { Text("e.g. Unit Test 1, Half Yearly") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("result_exam_input")
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = subject,
                            onValueChange = { subject = it; formError = null },
                            label = { Text("Subject *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("result_subject_input")
                        )
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = obtainedMarksText,
                                onValueChange = { obtainedMarksText = it.filter { ch -> ch.isDigit() }; formError = null },
                                label = { Text("Obtained *") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f).testTag("result_obtained_input")
                            )
                            OutlinedTextField(
                                value = maxMarksText,
                                onValueChange = { maxMarksText = it.filter { ch -> ch.isDigit() }; formError = null },
                                label = { Text("Max Marks *") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f).testTag("result_max_input")
                            )
                        }
                    }
                    if (previewGrade != null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "Auto Grade: $previewGrade",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = remarks,
                            onValueChange = { remarks = it },
                            label = { Text("Teacher Remarks (Optional)") },
                            placeholder = { Text("e.g. Good progress, keep it up") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        PhotoPickerField(
                            photoBase64 = resultPhotoBase64,
                            label = "Attach Marksheet / Result Photo",
                            testTagPrefix = "result_photo_picker",
                            onPhotoChanged = { resultPhotoBase64 = it }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = classStudents.isNotEmpty(),
                onClick = {
                    val stu = selectedStudent
                    if (stu == null) {
                        formError = "Please select a student."
                        return@Button
                    }
                    val obt = obtainedMarksText.trim().toIntOrNull()
                    val mx = maxMarksText.trim().toIntOrNull()
                    if (obt == null || mx == null) {
                        formError = "Please enter valid numeric marks."
                        return@Button
                    }
                    val (ok, msg) = SchoolRepository.addExamResult(
                        teacherName = teacherName,
                        student = stu,
                        examName = examName,
                        subject = subject,
                        maxMarks = mx,
                        obtainedMarks = obt,
                        remarks = remarks,
                        photoBase64 = resultPhotoBase64
                    )
                    if (ok) {
                        onSent(msg)
                    } else {
                        formError = msg
                    }
                },
                modifier = Modifier.testTag("confirm_send_result_button")
            ) {
                Text("Send Result")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ApplyTeacherLeaveDialog(
    teacherId: String,
    teacherName: String,
    teacherLoginId: String,
    classTeacherOf: String,
    onDismiss: () -> Unit,
    onSubmitted: (String) -> Unit
) {
    var fromDate by remember { mutableStateOf(SchoolRepository.todayDate()) }
    var toDate by remember { mutableStateOf(SchoolRepository.todayDate()) }
    var reason by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Apply for Leave (To School Admin)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (formError != null) {
                    Text(formError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    text = "Teacher: $teacherName ($teacherLoginId)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = fromDate,
                    onValueChange = { fromDate = it },
                    label = { Text("From Date (DD-MM-YYYY)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("teacher_leave_from_input")
                )
                OutlinedTextField(
                    value = toDate,
                    onValueChange = { toDate = it },
                    label = { Text("To Date (DD-MM-YYYY)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("teacher_leave_to_input")
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it; formError = null },
                    label = { Text("Reason for Leave *") },
                    placeholder = { Text("e.g. Medical leave / Personal work") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("teacher_leave_reason_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val (ok, msg) = SchoolRepository.submitTeacherLeaveRequest(
                        teacherId = teacherId,
                        teacherName = teacherName,
                        teacherLoginId = teacherLoginId,
                        classTeacherOf = classTeacherOf,
                        fromDate = fromDate,
                        toDate = toDate,
                        reason = reason
                    )
                    if (ok) {
                        onSubmitted(msg)
                    } else {
                        formError = msg
                    }
                },
                modifier = Modifier.testTag("confirm_teacher_leave_button")
            ) {
                Text("Submit Leave")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
