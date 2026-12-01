package com.example.firebase

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.example.firebase.ui.theme.FireBaseTheme
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
data object TasksRoute : NavKey

@Serializable
data class EditTaskRoute(val taskId: String = "") : NavKey

@Serializable
data object AuthRoute : NavKey

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FireBaseTheme {
                Navigation()
            }
        }
    }
}

@Composable
fun Navigation() {
    val backStack = rememberNavBackStack(TasksRoute)
    val tasksViewModel: TasksViewModel = viewModel()
    val context = LocalContext.current

    NavDisplay(
        backStack = backStack,
        onBack = {
            if (backStack.size > 1) {
                backStack.removeLastOrNull()
            } else {
                (context as? ComponentActivity)?.finish()
            }
        },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        transitionSpec = {
            ContentTransform(
                slideInHorizontally(initialOffsetX = { it }),
                slideOutHorizontally()
            )
        },
        popTransitionSpec = {
            ContentTransform(
                slideInHorizontally(),
                slideOutHorizontally(targetOffsetX = { it })
            )
        },
        entryProvider = entryProvider {
            entry<TasksRoute> {
                TasksScreen(
                    viewModel = tasksViewModel,
                    onAddTask = { backStack.add(EditTaskRoute("")) },
                    onEditTask = { id -> backStack.add(EditTaskRoute(id)) },
                    onOpenAuth = { backStack.add(AuthRoute) }
                )
            }
            entry<EditTaskRoute> { key ->
                EditTaskScreen(
                    taskId = key.taskId,
                    viewModel = tasksViewModel,
                    onBackClick = { backStack.removeLastOrNull() }
                )
            }
            entry<AuthRoute> {
                AuthScreen(
                    onAuthSuccess = {
                        backStack.removeLastOrNull()
                    }
                )
            }
        }
    )
}

data class Task(
    val id: String = "",
    val title: String = "",
    val priority: String = "Media",
    val dueDate: String = "",
    val completed: Boolean = false,
    val flag: Boolean = false,
    val userId: String = ""
)

class TasksViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    private val database = realtimeDatabase()
    private val tasksRef = database.getReference("tasks")

    private var currentUid: String? = null
    private var tasksListener: ValueEventListener? = null

    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val tasks: StateFlow<List<Task>> = _tasks.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(auth.currentUser != null)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _statusMessage = MutableStateFlow("Verificando sesión...")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        if (user != null) {
            _isLoggedIn.value = true
            _statusMessage.value = "Sesión activa: ${user.email ?: user.uid}"
            escucharTareas(user.uid)
        } else {
            _isLoggedIn.value = false
            _statusMessage.value = "Inicia sesión para ver y guardar tus tareas"
            removerListener()
            _tasks.value = emptyList()
        }
    }

    init {
        auth.addAuthStateListener(authStateListener)
    }

    private fun removerListener() {
        val uid = currentUid
        val listener = tasksListener
        if (uid != null && listener != null) {
            tasksRef.child(uid).removeEventListener(listener)
        }
        tasksListener = null
        currentUid = null
    }

    private fun escucharTareas(uid: String) {
        removerListener()
        currentUid = uid
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val list = snapshot.children.mapNotNull { child ->
                    child.getValue(Task::class.java)?.copy(id = child.key ?: "")
                }
                _tasks.value = list
            }

            override fun onCancelled(error: DatabaseError) {
                _statusMessage.value = "Error Realtime DB: ${error.message}"
            }
        }
        tasksListener = listener
        tasksRef.child(uid).addValueEventListener(listener)
    }

    fun getTaskById(taskId: String): Task? = _tasks.value.find { it.id == taskId }

    fun saveTask(id: String, title: String, priority: String, dueDate: String, flag: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return

        val userTasksRef = tasksRef.child(uid)
        val taskId = id.ifEmpty { userTasksRef.push().key ?: return }

        val task = Task(
            id = taskId,
            title = cleanTitle,
            priority = priority,
            dueDate = dueDate.trim(),
            completed = getTaskById(id)?.completed ?: false,
            flag = flag,
            userId = uid
        )

        userTasksRef.child(taskId).setValue(task)
    }

    fun toggleCompleted(task: Task) {
        val uid = auth.currentUser?.uid ?: return
        if (task.id.isEmpty()) return
        tasksRef.child(uid).child(task.id).child("completed").setValue(!task.completed)
    }

    fun toggleFlag(task: Task) {
        val uid = auth.currentUser?.uid ?: return
        if (task.id.isEmpty()) return
        tasksRef.child(uid).child(task.id).child("flag").setValue(!task.flag)
    }

    fun deleteTask(taskId: String) {
        val uid = auth.currentUser?.uid ?: return
        if (taskId.isEmpty()) return
        tasksRef.child(uid).child(taskId).removeValue()
    }

    override fun onCleared() {
        super.onCleared()
        auth.removeAuthStateListener(authStateListener)
        removerListener()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    viewModel: TasksViewModel,
    onAddTask: () -> Unit,
    onEditTask: (String) -> Unit,
    onOpenAuth: () -> Unit
) {
    val tasks by viewModel.tasks.collectAsState()
    val status by viewModel.statusMessage.collectAsState()
    val isLoggedIn by viewModel.isLoggedIn.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Make It So - Tareas") },
                actions = {
                    IconButton(onClick = onOpenAuth) {
                        Icon(Icons.Default.Person, contentDescription = "Cuenta")
                    }
                }
            )
        },
        floatingActionButton = {
            if (isLoggedIn) {
                FloatingActionButton(onClick = onAddTask) {
                    Icon(Icons.Default.Add, contentDescription = "Nueva tarea")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            Text(
                text = status,
                style = MaterialTheme.typography.labelMedium,
                color = Color.Gray,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            if (!isLoggedIn) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Necesitas iniciar sesión para guardar tareas en Firebase.")
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = onOpenAuth) {
                        Text("Iniciar sesión / Crear cuenta")
                    }
                }
            } else if (tasks.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No hay tareas aún. Presiona + para agregar una.")
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tasks, key = { it.id }) { task ->
                        TaskItemCard(
                            task = task,
                            onCheckedChange = { viewModel.toggleCompleted(task) },
                            onFlagClick = { viewModel.toggleFlag(task) },
                            onDeleteClick = { viewModel.deleteTask(task.id) },
                            onClick = { onEditTask(task.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskItemCard(
    task: Task,
    onCheckedChange: () -> Unit,
    onFlagClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = task.completed,
                onCheckedChange = { onCheckedChange() }
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None
                )
                val detalles = buildString {
                    append("Prioridad: ${task.priority}")
                    if (task.dueDate.isNotBlank()) append(" • Vence: ${task.dueDate}")
                }
                Text(
                    text = detalles,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray
                )
            }
            IconButton(onClick = onFlagClick) {
                Icon(
                    imageVector = if (task.flag) Icons.Filled.Flag else Icons.Outlined.Flag,
                    contentDescription = "Marcar",
                    tint = if (task.flag) Color(0xFFE65100) else Color.Gray
                )
            }
            IconButton(onClick = onDeleteClick) {
                Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = Color.Red)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTaskScreen(
    taskId: String,
    viewModel: TasksViewModel,
    onBackClick: () -> Unit
) {
    val existingTask = remember(taskId) { viewModel.getTaskById(taskId) }

    var title by remember { mutableStateOf(existingTask?.title ?: "") }
    var dueDate by remember { mutableStateOf(existingTask?.dueDate ?: "") }
    var priority by remember { mutableStateOf(existingTask?.priority ?: "Media") }
    var flag by remember { mutableStateOf(existingTask?.flag ?: false) }

    val priorities = listOf("Baja", "Media", "Alta")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (taskId.isEmpty()) "Nueva tarea" else "Editar tarea") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Título de la tarea") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = dueDate,
                onValueChange = { dueDate = it },
                label = { Text("Fecha de vencimiento (ej. 25/11/2026)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Text("Prioridad", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                priorities.forEach { option ->
                    FilterChip(
                        selected = priority == option,
                        onClick = { priority = option },
                        label = { Text(option) }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Marcar como importante")
                Switch(checked = flag, onCheckedChange = { flag = it })
            }

            Button(
                onClick = {
                    viewModel.saveTask(taskId, title, priority, dueDate, flag)
                    onBackClick()
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Guardar tarea")
            }
        }
    }
}
