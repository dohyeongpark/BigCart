package com.ssafy.bigcart.server.splitroom.dto;

import com.ssafy.bigcart.server.splitroom.domain.SplitRoomStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** split_room 한 행. 가격과 낱개 수는 방을 만든 때의 값이다. */
public class SplitRoomRowDto {

    private long id;
    private long storeId;
    private long productId;
    private long hostId;
    private String title;
    private int bundlePrice;
    private int totalCount;
    private int unitPrice;
    private SplitRoomStatus status;
    private LocalDate deliveryDate;
    private LocalDateTime closesAt;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public long getStoreId() { return storeId; }
    public void setStoreId(long storeId) { this.storeId = storeId; }
    public long getProductId() { return productId; }
    public void setProductId(long productId) { this.productId = productId; }
    public long getHostId() { return hostId; }
    public void setHostId(long hostId) { this.hostId = hostId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public int getBundlePrice() { return bundlePrice; }
    public void setBundlePrice(int bundlePrice) { this.bundlePrice = bundlePrice; }
    public int getTotalCount() { return totalCount; }
    public void setTotalCount(int totalCount) { this.totalCount = totalCount; }
    public int getUnitPrice() { return unitPrice; }
    public void setUnitPrice(int unitPrice) { this.unitPrice = unitPrice; }
    public SplitRoomStatus getStatus() { return status; }
    public void setStatus(SplitRoomStatus status) { this.status = status; }
    public LocalDate getDeliveryDate() { return deliveryDate; }
    public void setDeliveryDate(LocalDate deliveryDate) { this.deliveryDate = deliveryDate; }
    public LocalDateTime getClosesAt() { return closesAt; }
    public void setClosesAt(LocalDateTime closesAt) { this.closesAt = closesAt; }
}
