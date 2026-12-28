package com.ktv.transaction.booking.record;

import com.ktv.transaction.client.dto.RoomReadDTO;
import com.ktv.transaction.client.dto.RoomTypeReadDTO;
import com.ktv.transaction.client.dto.SetMealReadDTO;
import com.ktv.transaction.client.dto.StoreReadDTO;

public record PreparedBooking(
        Long roomId,
        Long setMealId,
        SetMealReadDTO setMeal,
        RoomReadDTO room,
        StoreReadDTO store,
        RoomTypeReadDTO roomType) {
}
