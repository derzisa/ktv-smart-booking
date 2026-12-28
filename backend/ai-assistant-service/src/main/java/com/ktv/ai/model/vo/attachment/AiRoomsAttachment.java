package com.ktv.ai.model.vo.attachment;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/** 附件 ROOMS（openapi v4.4.0 AiRoomsAttachment）：LIST=listStoreRooms 浏览；AVAILABILITY=queryAvailableRooms 可约。 */
@Getter
@Setter
public class AiRoomsAttachment extends AiAttachment {

    public static final String TYPE = "ROOMS";
    public static final String MODE_LIST = "LIST";
    public static final String MODE_AVAILABILITY = "AVAILABILITY";

    private String mode;
    private Long storeId;
    private String storeName;
    private LocalTime openTime;
    private LocalTime closeTime;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer durationMinutes;
    private Integer totalRooms;
    private Integer availableCount;
    private List<AiRoomItem> rooms;

    public AiRoomsAttachment() {
        super(TYPE);
    }

    public AiRoomsAttachment(String type, String mode, Long storeId, String storeName, LocalTime openTime,
                             LocalTime closeTime, LocalDateTime startTime, LocalDateTime endTime,
                             Integer durationMinutes, Integer totalRooms, Integer availableCount,
                             List<AiRoomItem> rooms) {
        super(type);
        this.mode = mode;
        this.storeId = storeId;
        this.storeName = storeName;
        this.openTime = openTime;
        this.closeTime = closeTime;
        this.startTime = startTime;
        this.endTime = endTime;
        this.durationMinutes = durationMinutes;
        this.totalRooms = totalRooms;
        this.availableCount = availableCount;
        this.rooms = rooms == null ? List.of() : rooms;
    }

    public static AiRoomsAttachment list(Long storeId, String storeName, LocalTime openTime, LocalTime closeTime,
                                         List<AiRoomItem> rooms) {
        return new AiRoomsAttachment(TYPE, MODE_LIST, storeId, storeName, openTime, closeTime,
                null, null, null, null, null, rooms);
    }

    public static AiRoomsAttachment availability(String storeName, LocalDateTime startTime, LocalDateTime endTime,
                                                 int durationMinutes, int totalRooms, int availableCount,
                                                 List<AiRoomItem> rooms) {
        return new AiRoomsAttachment(TYPE, MODE_AVAILABILITY, null, storeName, null, null,
                startTime, endTime, durationMinutes, totalRooms, availableCount, rooms);
    }
}
