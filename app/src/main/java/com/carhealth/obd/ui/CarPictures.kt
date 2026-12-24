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
            Area.COOLING to Offset(0.213f, 0.537f),
            Area.ENGINE to Offset(0.352f, 0.461f),
            Area.FUEL_AIR to Offset(0.237f, 0.424f),
            Area.ELECTRICAL to Offset(0.223f, 0.396f),
            Area.GEARBOX to Offset(0.450f, 0.246f),
            Area.BRAKES to Offset(0.538f, 0.754f),
            Area.BODY to Offset(0.587f, 0.135f),
            Area.EXHAUST to Offset(0.927f, 0.384f),
        ),
        lamps = listOf(Offset(0.366f, 0.620f), Offset(0.118f, 0.565f)),
        wheels = mapOf(
            Wheel.FRONT_LEFT to Offset(0.198f, 0.270f),
            Wheel.FRONT_RIGHT to Offset(0.802f, 0.270f),
            Wheel.REAR_LEFT to Offset(0.198f, 0.763f),
            Wheel.REAR_RIGHT to Offset(0.802f, 0.763f),
        ),
    ),
    Body.SEDAN to CarPicture(
        R.drawable.car_sedan_hero, R.drawable.car_sedan_hero_lit, R.drawable.car_sedan_top,
        spots = mapOf(
            Area.COOLING to Offset(0.213f, 0.580f),
            Area.ENGINE to Offset(0.347f, 0.501f),
            Area.FUEL_AIR to Offset(0.244f, 0.467f),
            Area.ELECTRICAL to Offset(0.238f, 0.438f),
            Area.GEARBOX to Offset(0.450f, 0.274f),
            Area.BRAKES to Offset(0.521f, 0.775f),
            Area.BODY to Offset(0.583f, 0.194f),
            Area.EXHAUST to Offset(0.916f, 0.412f),
        ),
        lamps = listOf(Offset(0.373f, 0.656f), Offset(0.101f, 0.594f)),
        wheels = mapOf(
            Wheel.FRONT_LEFT to Offset(0.208f, 0.263f),
            Wheel.FRONT_RIGHT to Offset(0.792f, 0.263f),
            Wheel.REAR_LEFT to Offset(0.208f, 0.715f),
            Wheel.REAR_RIGHT to Offset(0.792f, 0.715f),
        ),
    ),
    Body.SUV5 to CarPicture(
        R.drawable.car_suv5_hero, R.drawable.car_suv5_hero_lit, R.drawable.car_suv5_top,
        spots = mapOf(
            Area.COOLING to Offset(0.212f, 0.471f),
            Area.ENGINE to Offset(0.348f, 0.419f),
            Area.FUEL_AIR to Offset(0.242f, 0.388f),
            Area.ELECTRICAL to Offset(0.233f, 0.362f),
            Area.GEARBOX to Offset(0.450f, 0.182f),
            Area.BRAKES to Offset(0.504f, 0.773f),
            Area.BODY to Offset(0.584f, 0.096f),
            Area.EXHAUST to Offset(0.921f, 0.369f),
        ),
        lamps = listOf(Offset(0.342f, 0.591f), Offset(0.096f, 0.538f)),
        wheels = mapOf(
            Wheel.FRONT_LEFT to Offset(0.198f, 0.253f),
            Wheel.FRONT_RIGHT to Offset(0.802f, 0.253f),
            Wheel.REAR_LEFT to Offset(0.198f, 0.739f),
            Wheel.REAR_RIGHT to Offset(0.802f, 0.739f),
        ),
    ),
    Body.SUV7 to CarPicture(
        R.drawable.car_suv7_hero, R.drawable.car_suv7_hero_lit, R.drawable.car_suv7_top,
        spots = mapOf(
            Area.COOLING to Offset(0.212f, 0.480f),
            Area.ENGINE to Offset(0.343f, 0.419f),
            Area.FUEL_AIR to Offset(0.247f, 0.389f),
            Area.ELECTRICAL to Offset(0.242f, 0.383f),
            Area.GEARBOX to Offset(0.450f, 0.192f),
            Area.BRAKES to Offset(0.521f, 0.783f),
            Area.BODY to Offset(0.583f, 0.090f),
            Area.EXHAUST to Offset(0.914f, 0.363f),
        ),
        lamps = listOf(Offset(0.380f, 0.628f), Offset(0.106f, 0.567f)),
        wheels = mapOf(
            Wheel.FRONT_LEFT to Offset(0.199f, 0.263f),
            Wheel.FRONT_RIGHT to Offset(0.801f, 0.263f),
            Wheel.REAR_LEFT to Offset(0.199f, 0.718f),
            Wheel.REAR_RIGHT to Offset(0.801f, 0.718f),
        ),
    ),
)
