package com.teacher.gradebook

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.teacher.gradebook.ui.GradebookApp
import com.teacher.gradebook.ui.GradebookTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { GradebookTheme { GradebookApp() } }
    }
}
