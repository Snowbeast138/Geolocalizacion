package com.example.geolocalizacion

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

class MapsActivity : AppCompatActivity(), OnMapReadyCallback, GoogleMap.OnMarkerClickListener {
    private lateinit var mMap: GoogleMap
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var ubicacionActual: Location? = null
    private var polylineActual: Polyline? = null
    private var destinoSeleccionado: LatLng? = null

    // ¡IMPORTANTE! Reemplaza esto con tu API Key real para que funcione la Directions API
    private val GOOGLE_MAPS_API_KEY = "AIzaSyCDLTHEVSR9aPh0eS9r9SA2pUlcYpKSD2E"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_maps)

        val mapFragment = supportFragmentManager.findFragmentById(R.id.map) as SupportMapFragment
        mapFragment.getMapAsync(this)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        val btnJSON = findViewById<Button>(R.id.btnRutaJSON)
        val btnIntent = findViewById<Button>(R.id.btnGoogleMapsIntent)

        btnJSON.setOnClickListener {
            cargarMarcadoresDesdeJSON()
        }

        btnIntent.setOnClickListener {
            mostrarDialogoRutasMaps()
        }
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap
        mMap.setOnMarkerClickListener(this)
        obtenerUbicacionActual()
    }

    private fun obtenerUbicacionActual() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            mMap.isMyLocationEnabled = true
            fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
                if (location != null) {
                    ubicacionActual = location
                    val latLngActual = LatLng(location.latitude, location.longitude)
                    mMap.animateCamera(CameraUpdateFactory.newLatLngZoom(latLngActual, 13f))
                } else {
                    Toast.makeText(this, "Buscando ubicación...", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 999)
        }
    }

    private fun cargarMarcadoresDesdeJSON() {
        val jsonString = """
            [
                {"lugar": "Centro Histórico", "lat": 20.676667, "lng": -103.347500},
                {"lugar": "Acuario Michin", "lat": 20.690497, "lng": -103.351298},
                {"lugar": "Zoológico de GDL", "lat": 20.724722, "lng": -103.308889},
                {"lugar": "CETI Colomos", "lat": 20.702164, "lng": -103.388835},
                {"lugar": "Estadio Jalisco", "lat": 20.706111, "lng": -103.326389}
            ]
        """.trimIndent()

        try {
            val jsonArray = JSONArray(jsonString)
            mMap.clear()
            polylineActual = null

            for (i in 0 until jsonArray.length()) {
                val objeto = jsonArray.getJSONObject(i)
                val nombre = objeto.getString("lugar")
                val lat = objeto.getDouble("lat")
                val lng = objeto.getDouble("lng")

                mMap.addMarker(
                    MarkerOptions().position(LatLng(lat, lng)).title(nombre).snippet("Toca para trazar ruta por calles")
                )
            }
            Toast.makeText(this, "Selecciona un destino.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) { e.printStackTrace() }
    }

    // EVENTO: Trazar ruta POR CALLES usando Directions API
    override fun onMarkerClick(marker: Marker): Boolean {
        if (ubicacionActual != null) {
            val origen = LatLng(ubicacionActual!!.latitude, ubicacionActual!!.longitude)
            destinoSeleccionado = marker.position

            marker.showInfoWindow()
            Toast.makeText(this, "Calculando ruta...", Toast.LENGTH_SHORT).show()

            // Consumir la API en un hilo secundario para no bloquear la app
            trazarRutaPorCalles(origen, destinoSeleccionado!!)
        } else {
            Toast.makeText(this, "Aún no se obtiene tu ubicación", Toast.LENGTH_SHORT).show()
        }
        return true
    }

    // CONSUMO DE DIRECTIONS API
    private fun trazarRutaPorCalles(origen: LatLng, destino: LatLng) {
        val url = "https://maps.googleapis.com/maps/api/directions/json?origin=${origen.latitude},${origen.longitude}&destination=${destino.latitude},${destino.longitude}&key=$GOOGLE_MAPS_API_KEY"

        Thread {
            try {
                val responseData = URL(url).readText()

                // ESTO ES NUEVO: Imprimirá la respuesta cruda de Google en tu Logcat
                Log.d("DIRECTIONS_API", "Respuesta de Google: $responseData")

                val jsonResponse = JSONObject(responseData)
                val status = jsonResponse.getString("status")

                if (status == "OK") {
                    val routes = jsonResponse.getJSONArray("routes")
                    if (routes.length() > 0) {
                        val points = routes.getJSONObject(0).getJSONObject("overview_polyline").getString("points")
                        val decodedPath = decodificarPolyline(points)

                        runOnUiThread {
                            polylineActual?.remove()
                            polylineActual = mMap.addPolyline(
                                PolylineOptions().addAll(decodedPath).width(12f).color(Color.BLUE).geodesic(true)
                            )
                        }
                    }
                } else {
                    // Si Google rechaza la petición, mostrará el motivo en el logcat
                    Log.e("DIRECTIONS_API", "Error de Google: Status = $status")
                    val errorMessage = if (jsonResponse.has("error_message")) jsonResponse.getString("error_message") else "Error desconocido"
                    Log.e("DIRECTIONS_API", "Mensaje de Google: $errorMessage")

                    runOnUiThread { Toast.makeText(this, "Error API: $status", Toast.LENGTH_LONG).show() }
                }
            } catch (e: Exception) {
                Log.e("DIRECTIONS_API", "Excepción al conectar", e)
                runOnUiThread { Toast.makeText(this, "Error al conectar con Directions API", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    // ALGORITMO: Decodificador de la polilínea encriptada de Google Maps
    private fun decodificarPolyline(encoded: String): List<LatLng> {
        val poly = ArrayList<LatLng>()
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0

        while (index < len) {
            var b: Int
            var shift = 0
            var result = 0
            do {
                b = encoded[index++].code - 63
                result = result or (b and 0x1f shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlat = if (result and 1 != 0) (result shr 1).inv() else result shr 1
            lat += dlat

            shift = 0
            result = 0
            do {
                b = encoded[index++].code - 63
                result = result or (b and 0x1f shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlng = if (result and 1 != 0) (result shr 1).inv() else result shr 1
            lng += dlng

            poly.add(LatLng(lat.toDouble() / 1E5, lng.toDouble() / 1E5))
        }
        return poly
    }

    // CUADRO DE DIÁLOGO PARA ABRIR LA APP EXTERNA DE MAPS
    private fun mostrarDialogoRutasMaps() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 10)
        }

        val inputOrigen = EditText(this).apply { hint = "Origen (Ej: Mi ubicacion, CETI, 20.6,-103.3)" }
        val inputDestino = EditText(this).apply { hint = "Destino (Ej: Estadio Jalisco, Zapopan)" }

        // Autocompletar con coordenadas si ya hay ubicación o destino seleccionado
        if (ubicacionActual != null) inputOrigen.setText("${ubicacionActual!!.latitude},${ubicacionActual!!.longitude}")
        if (destinoSeleccionado != null) inputDestino.setText("${destinoSeleccionado!!.latitude},${destinoSeleccionado!!.longitude}")

        layout.addView(inputOrigen)
        layout.addView(inputDestino)

        AlertDialog.Builder(this)
            .setTitle("Navegar en Google Maps")
            .setMessage("Verifica o edita tu origen y destino:")
            .setView(layout)
            .setPositiveButton("Abrir Maps") { _, _ ->
                abrirGoogleMapsApp(inputOrigen.text.toString(), inputDestino.text.toString())
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun abrirGoogleMapsApp(origen: String, destino: String) {
        if (origen.isBlank() || destino.isBlank()) {
            Toast.makeText(this, "Ambos campos son requeridos", Toast.LENGTH_SHORT).show()
            return
        }

        // URI universal multiplataforma para iniciar direcciones
        val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&origin=$origen&destination=$destino")
        val mapIntent = Intent(Intent.ACTION_VIEW, uri)
        mapIntent.setPackage("com.google.android.apps.maps")

        if (mapIntent.resolveActivity(packageManager) != null) {
            startActivity(mapIntent)
        } else {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
    }

    fun map(view: View) {
        when (view.id) {
            R.id.activity_maps_map -> mMap.mapType = GoogleMap.MAP_TYPE_NORMAL
            R.id.activity_maps_terrain -> mMap.mapType = GoogleMap.MAP_TYPE_SATELLITE
            R.id.activity_maps_hybrid -> mMap.mapType = GoogleMap.MAP_TYPE_HYBRID
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 999 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            obtenerUbicacionActual()
        }
    }
}