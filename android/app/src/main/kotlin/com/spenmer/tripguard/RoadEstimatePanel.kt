package com.spenmer.tripguard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.spenmer.tripguard.domain.*
import kotlin.math.cos
import kotlin.math.min

/** Schematic only: no map tiles, road labels, live location or navigation claim. */
@Composable
internal fun RoadEstimatePanel(estimate:RoadRouteEstimate,clock:()->Long={System.currentTimeMillis()}){
    var now by remember(estimate){mutableLongStateOf(clock())}
    LaunchedEffect(estimate){while(true){now=clock();kotlinx.coroutines.delay(1000)}}
    if(!RoadEstimatePolicy.validEstimate(estimate,now)){
        Text("Route estimate expired or unavailable. Request a fresh route.")
        return
    }
    val points=estimate.geometry.points
    val coords=remember(points){
        val origin=points.first()
        val scale=cos(Math.toRadians(origin.latitude))
        val unwrapped=mutableListOf(0.0)
        for((a,b) in points.zipWithNext())unwrapped.add(unwrapped.last()+((b.longitude-a.longitude+540.0)%360.0)-180.0)
        points.mapIndexed{i,p->Pair(unwrapped[i]*scale,-(p.latitude-origin.latitude))}
    }
    val line=MaterialTheme.colorScheme.primary
    val surface=MaterialTheme.colorScheme.surfaceVariant
    OutlinedCard(Modifier.fillMaxWidth()){
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Route estimate",style=MaterialTheme.typography.titleLarge)
            Text(String.format(java.util.Locale.US,"%.1f km · %d min estimated travel",estimate.distanceMetres/1000.0,(estimate.durationSeconds+59)/60))
            Text("Source: "+estimate.geometry.source,style=MaterialTheme.typography.bodySmall)
            Canvas(Modifier.fillMaxWidth().height(160.dp)){
                drawRect(surface)
                val minX=coords.minOf{it.first};val maxX=coords.maxOf{it.first}
                val minY=coords.minOf{it.second};val maxY=coords.maxOf{it.second}
                val margin=12.dp.toPx()
                val factor=min((size.width-2*margin).coerceAtLeast(1f)/(maxX-minX).coerceAtLeast(0.000001),
                    (size.height-2*margin).coerceAtLeast(1f)/(maxY-minY).coerceAtLeast(0.000001))
                val offsets=coords.map{Offset((size.width/2+(it.first-(minX+maxX)/2)*factor).toFloat(),(size.height/2+(it.second-(minY+maxY)/2)*factor).toFloat())}
                val path=Path().apply{moveTo(offsets.first().x,offsets.first().y);offsets.drop(1).forEach{lineTo(it.x,it.y)}}
                drawPath(path,line,style=Stroke(width=4.dp.toPx()))
                drawCircle(line,5.dp.toPx(),offsets.first())
                drawCircle(line,7.dp.toPx(),offsets.last())
            }
            Text("Schematic route shape, not a street map. Not turn-by-turn navigation.",style=MaterialTheme.typography.bodySmall)
        }
    }
}
