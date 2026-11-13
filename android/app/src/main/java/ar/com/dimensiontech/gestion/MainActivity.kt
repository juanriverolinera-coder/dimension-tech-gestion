package ar.com.dimensiontech.gestion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0B1220)) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Text("DIMENSIÓN TECH", color = Color(0xFF65AFFF), fontWeight = FontWeight.Bold)
                        Text("Gestión del taller", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF14243A))) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Aplicación Android", color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Base inicial de la aplicación. La conexión con el backend se habilitará cuando los contratos API estén aprobados.",
                                    color = Color(0xFFB8C7DC)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}