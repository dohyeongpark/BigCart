package com.ssafy.bigcart.server.splitroom.dto;

import com.ssafy.bigcart.server.splitroom.domain.SplitRoomStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** split_room 한 행. */
public class SplitRoomRowDto {

    private long id;
    private long storeId;
    private long hostId;
    private String title;
    private SplitRoomStatus status;
    private LocalDate deliveryDate;
    private LocalDateTime closesAt;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getStoreId() { return storeId; }
    public void setStoreId(long storeId) { this.storeId = storeId; }
    public long getHostId() { return hostId; }
    public void setHostId(long hostId) { this.hostId = hostId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public SplitRoomStatus getStatus() { return status; }
    public void setStatus(SplitRoomStatus status) { this.status = status; }
    public LocalDate getDeliveryDate() { return deliveryDate; }
    public void setDeliveryDate(LocalDate deliveryDate) { this.deliveryDate = deliveryDate; }
    public LocalDateTime getClosesAt() { return closesAt; }
    public void setClosesAt(LocalDateTime closesAt) { this.closesAt = closesAt; }
}
