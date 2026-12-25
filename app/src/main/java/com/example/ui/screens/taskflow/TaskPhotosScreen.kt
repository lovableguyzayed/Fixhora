package com.example.ui.screens.taskflow

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.BluePrimary
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType

import androidx.lifecycle.viewmodel.compose.viewModel

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage

@Composable
fun TaskPhotosScreen(onNext: () -> Unit, viewModel: TaskViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        uris.forEach { uri ->
            if (uiState.photoUris.size < 5 && !uiState.photoUris.contains(uri.toString())) {
                viewModel.addPhotoUri(uri.toString())
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
    ) {
        Text(
            text = "Add photos (optional)",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
        
        Text(
            text = "Add photos to help helpers understand the task better.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 24.dp)
        )
        
        // Upload Area
        OutlinedCard(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clickable {
                    if (uiState.photoUris.size < 5) {
                        photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, BluePrimary.copy(alpha = 0.3f))
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BluePrimary.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = BluePrimary)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text("Upload photos", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text("Tap to select photos from gallery", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        
        Spacer(modifier = Modifier.height(24.dp))
        
        // Added photos section title and mock-loader helper
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Added photos", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text("${uiState.photoUris.size}/5", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        
        Spacer(modifier = Modifier.height(12.dp))
        
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(uiState.photoUris) { uriString ->
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.LightGray)
                ) {
                    AsyncImage(
                        model = uriString,
                        contentDescription = "Uploaded photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Close button overlay
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.8f))
                            .clickable { viewModel.removePhotoUri(uriString) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.Black)
                    }
                }
            }
            
            if (uiState.photoUris.size < 5) {
                item {
                    // Add More Button
                    OutlinedCard(
                        modifier = Modifier
                            .size(80.dp)
                            .clickable {
                                photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = BluePrimary)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
        
        // --- Task Details & Budget inputs ---
        Text("Task Details", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
        Spacer(modifier = Modifier.height(12.dp))

        var titleError by remember { mutableStateOf(false) }
        var showMissing by remember { mutableStateOf(false) }

        OutlinedTextField(
            value = uiState.descriptionTitle,
            onValueChange = { 
                viewModel.updateDescription(it, uiState.descriptionDetails)
                if (it.isNotBlank()) titleError = false
            },
            label = { Text("Task Title *") },
            placeholder = { Text("e.g. Clean my kitchen sink / fix wood drawer") },
            isError = titleError,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
            )
        )
        if (titleError) {
            Text("Title is required to post the task", color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
        }

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = uiState.descriptionDetails,
            onValueChange = { viewModel.updateDescription(uiState.descriptionTitle, it) },
            label = { Text("Detailed Description") },
            placeholder = { Text("Provide details like what tools are needed, special requests, size of work etc.") },
            modifier = Modifier.fillMaxWidth().height(120.dp),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
            ),
            maxLines = 5
        )

        Spacer(modifier = Modifier.height(28.dp))

        WhenSection(
            day = uiState.neededOn,
            dayPart = uiState.neededTime,
            showError = showMissing,
            onChange = viewModel::updateNeeded
        )

        Spacer(modifier = Modifier.height(28.dp))

        ContactSection(
            name = uiState.customerName,
            phone = uiState.customerPhone,
            showError = showMissing,
            onChange = viewModel::updateContact
        )

        Spacer(modifier = Modifier.height(28.dp))

        Text("Set Budget Range (Optional)", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = uiState.minBudget,
                onValueChange = { viewModel.updateBudget(it, uiState.maxBudget) },
                label = { Text("Min Budget (₹)") },
                placeholder = { Text("e.g. 500") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                )
            )

            OutlinedTextField(
                value = uiState.maxBudget,
                onValueChange = { viewModel.updateBudget(uiState.minBudget, it) },
                label = { Text("Max Budget (₹)") },
                placeholder = { Text("e.g. 1500") },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                )
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
        
        // Tips Area
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        ) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Default.Lightbulb,
                    contentDescription = null,
                    tint = BluePrimary,
                    modifier = Modifier.padding(end = 12.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tips for better responses", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("• Add clear, well-lit photos", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("• Provide an accurate budget range so helpers can bid effectively", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("• Detail any special equipment/tools required", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        
        val missing = uiState.missingFields().filter { it != "category" && it != "area" }
        if (showMissing && missing.isNotEmpty()) {
            Text(
                "Please add: ${missing.joinToString(", ")}",
                color = MaterialTheme.colorScheme.error,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 16.dp)
            )
        }

        Button(
            onClick = {
                titleError = uiState.descriptionTitle.isBlank()
                showMissing = missing.isNotEmpty()
                if (missing.isEmpty()) onNext()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp)
                .height(56.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BluePrimary)
        ) {
            Text(
                text = "Continue",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WhenSection(day: String, dayPart: String, showError: Boolean, onChange: (String, String) -> Unit) {
    var showPicker by remember { mutableStateOf(false) }
    val today = dayFromToday(0)
    val tomorrow = dayFromToday(1)

    Text("When do you need it? *", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
    Spacer(modifier = Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChip("Today", day == today) { onChange(today, dayPart) }
        ChoiceChip("Tomorrow", day == tomorrow) { onChange(tomorrow, dayPart) }
        val otherDay = day.isNotBlank() && day != today && day != tomorrow
        ChoiceChip(if (otherDay) whenText(day, "any") else "Pick a date", otherDay) { showPicker = true }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        dayParts.forEach { (id, label) -> ChoiceChip(label, dayPart == id) { onChange(day, id) } }
    }
    if (showError && day.isBlank()) {
        Text("Choose a day", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
    }

    if (showPicker) {
        val pickerState = rememberDatePickerState(
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = !isPastDay(dayFromPicker(utcTimeMillis))
            }
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedDateMillis != null,
                    onClick = {
                        pickerState.selectedDateMillis?.let { onChange(dayFromPicker(it), dayPart) }
                        showPicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 14.sp) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BluePrimary, selectedLabelColor = Color.White)
    )
}

@Composable
private fun ContactSection(name: String, phone: String, showError: Boolean, onChange: (String, String) -> Unit) {
    Text("Your contact", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onBackground)
    Spacer(modifier = Modifier.height(12.dp))
    OutlinedTextField(
        value = name,
        onValueChange = { onChange(it, phone) },
        label = { Text("Your name *") },
        isError = showError && name.isBlank(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    )
    Spacer(modifier = Modifier.height(16.dp))
    val phoneWrong = showError && !isValidMobile(phone)
    OutlinedTextField(
        value = phone,
        onValueChange = { onChange(name, cleanMobile(it)) },
        label = { Text("Mobile number *") },
        prefix = { Text("+91 ") },
        isError = phoneWrong,
        supportingText = {
            Text(if (phoneWrong) "Enter a 10-digit mobile number" else "A helper sees your number only after accepting the job.")
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
    )
}
