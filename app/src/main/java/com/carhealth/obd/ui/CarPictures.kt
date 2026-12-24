package com.carhealth.obd.ui

import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.Offset
import com.carhealth.obd.R
import com.carhealth.obd.codes.Area
import com.carhealth.obd.data.Body
import com.carhealth.obd.health.Wheel

/** The pictures of one body type. Places are fractions of a picture's width and height. */
class CarPicture(
    @param:DrawableRes val hero: Int, @param:DrawableRes val heroLit: Int, @param:DrawableRes val top: Int,
    val spots: Map<Area, Offset>, val lamps: List<Offset>, val wheels: Map<Wheel, Offset>,
)

/** Written by art/pack.py. Do not edit by hand. */
val CAR_PICTURES = mapOf(
    Body.HATCHBACK to CarPicture(
        R.drawable.car_hatchback_hero, R.drawable.car_hatchback_hero_lit, R.drawable.car_hatchback_top,
        spots = mapOf(
            Area.COOLING to Offset(0.212f, 0.515f),
            Area.ENGINE to Offset(0.352f, 0.422f),
            Area.FUEL_AIR to Offset(0.236f, 0.388f),
            Area.ELECTRICAL to Offset(0.223f, 0.360f),
            Area.GEARBOX to Offset(0.450f, 0.208f),
            Area.BRAKES to Offset(0.566f, 0.755f),
            Area.BODY to Offset(0.587f, 0.088f),
            Area.EXHAUST to Offset(0.874f, 0.338f),
        ),
        lamps = listOf(Offset(0.384f, 0.590f), Offset(0.081f, 0.525f)),
        wheels = mapOf(
            Wheel.FRONT_LEFT to Offset(0.170f, 0.279f),
            Wheel.FRONT_RIGHT to Offset(0.830f, 0.279f),
            Wheel.REAR_LEFT to Offset(0.170f, 0.765f),
            Wheel.REAR_RIGHT to Offset(0.830f, 0.765f),
        ),
    ),
    Body.SEDAN to CarPicture(
        R.drawable.car_sedan_hero, R.drawable.car_sedan_hero_lit, R.drawable.car_sedan_top,
        spots = mapOf(
            Area.COOLING to Offset(0.213f, 0.540f),
            Area.ENGINE to Offset(0.347f, 0.484f),
            Area.FUEL_AIR to Offset(0.244f, 0.454f),
            Area.ELECTRICAL to Offset(0.238f, 0.429f),
            Area.GEARBOX to Offset(0.450f, 0.285f),
            Area.BRAKES to Offset(0.511f, 0.778f),
            Area.BODY to Offset(0.583f, 0.194f),
            Area.EXHAUST to Offset(0.883f, 0.390f),
        ),
        lamps = listOf(Offset(0.357f, 0.647f), Offset(0.089f, 0.587f)),
        wheels = mapOf(
            Wheel.FRONT_LEFT to Offset(0.211f, 0.257f),
            Wheel.FRONT_RIGHT to Offset(0.789f, 0.257f),
            Wheel.REAR_LEFT to Offset(0.211f, 0.722f),
            Wheel.REAR_RIGHT to Offset(0.789f, 0.722f),
        ),
    ),
    Body.SUV5 to CarPicture(
        R.drawable.car_suv5_hero, R.drawable.car_suv5_hero_lit, R.drawable.car_suv5_top,
        spots = mapOf(
            Area.COOLING to Offset(0.212f, 0.447f),
            Area.ENGINE to Offset(0.348f, 0.384f),
            Area.FUEL_AIR to Offset(0.241f, 0.356f),
            Area.ELECTRICAL to Offset(0.232f, 0.330f),
            Area.GEARBOX to Offset(0.450f, 0.175f),
            Area.BRAKES to Offset(0.560f, 0.775f),
            Area.BODY to Offset(0.584f, 0.075f),
            Area.EXHAUST to Offset(0.901f, 0.328f),
        ),
        lamps = listOf(Offset(0.359f, 0.525f), Offset(0.079f, 0.471f)),
        wheels = mapOf(
            Wheel.FRONT_LEFT to Offset(0.162f, 0.269f),
            Wheel.FRONT_RIGHT to Offset(0.838f, 0.269f),
            Wheel.REAR_LEFT to Offset(0.162f, 0.745f),
            Wheel.REAR_RIGHT to Offset(0.838f, 0.745f),
        ),
    ),
    Body.SUV7 to CarPicture(
        R.drawable.car_suv7_hero, R.drawable.car_suv7_hero_lit, R.drawable.car_suv7_top,
        spots = mapOf(
            Area.COOLING to Offset(0.211f, 0.415f),
            Area.ENGINE to Offset(0.342f, 0.371f),
            Area.FUEL_AIR to Offset(0.247f, 0.345f),
            Area.ELECTRICAL to Offset(0.242f, 0.322f),
            Area.GEARBOX to Offset(0.450f, 0.128f),
            Area.BRAKES to Offset(0.523f, 0.790f),
            Area.BODY to Offset(0.583f, 0.078f),
            Area.EXHAUST to Offset(0.878f, 0.331f),
        ),
        lamps = listOf(Offset(0.370f, 0.513f), Offset(0.071f, 0.456f)),
        wheels = mapOf(
            Wheel.FRONT_LEFT to Offset(0.190f, 0.255f),
            Wheel.FRONT_RIGHT to Offset(0.810f, 0.255f),
            Wheel.REAR_LEFT to Offset(0.190f, 0.713f),
            Wheel.REAR_RIGHT to Offset(0.810f, 0.713f),
        ),
    ),
)
