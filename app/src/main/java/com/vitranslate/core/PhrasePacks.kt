package com.vitranslate.core

/**
 * Ready-made phrases for the moments a traveller needs them most. Written in English and
 * translated on the phone into the other person's language when a pack is opened.
 */
enum class PhrasePack(val label: String, val phrases: List<String>) {
    TAXI(
        "Taxi",
        listOf(
            "Please take me to this address.",
            "How much will it cost to get there?",
            "Please use the meter.",
            "Please stop here.",
            "Can you wait for me for five minutes?",
            "Please drive more slowly.",
            "Please take me to the airport.",
            "Can I pay by card?",
            "Keep the change, thank you.",
        ),
    ),
    RESTAURANT(
        "Restaurant",
        listOf(
            "A table for two, please.",
            "Can I see the menu, please?",
            "What do you recommend?",
            "I am vegetarian. No meat or fish, please.",
            "I am allergic to nuts. Does this contain nuts?",
            "Not spicy, please.",
            "Can I have some water, please?",
            "This is delicious, thank you.",
            "The bill, please.",
            "Can I pay by card?",
        ),
    ),
    HOTEL(
        "Hotel",
        listOf(
            "I have a reservation under this name.",
            "What time is check-out?",
            "Is breakfast included?",
            "What is the Wi-Fi password?",
            "Can I leave my luggage here until later?",
            "The air conditioning in my room is not working.",
            "Can I have more towels, please?",
            "Please call a taxi for me.",
            "I would like to check out, please.",
        ),
    ),
    PHARMACY(
        "Pharmacy",
        listOf(
            "I need something for a headache.",
            "I need something for a fever.",
            "I have an upset stomach.",
            "I have a cough and a sore throat.",
            "I am allergic to penicillin.",
            "Do I need a prescription for this?",
            "How many times a day should I take this?",
            "Should I take this with food?",
            "Is there a doctor nearby?",
        ),
    ),
    SHOPPING(
        "Shopping",
        listOf(
            "How much does this cost?",
            "Can you give me a discount?",
            "Do you have this in a different size?",
            "Can I try this on?",
            "I am just looking, thank you.",
            "Can I pay by card?",
            "Can I have a receipt, please?",
            "Can I get a tax refund on this?",
        ),
    ),
    EMERGENCY(
        "Emergency",
        listOf(
            "Help! Please call the police.",
            "Please call an ambulance.",
            "I need a doctor urgently.",
            "I have lost my passport.",
            "My wallet has been stolen.",
            "I am lost. Can you help me?",
            "Where is the nearest hospital?",
            "Please call my embassy.",
            "There has been an accident.",
        ),
    ),
}
