package com.motoparts.erp.repository;

import com.motoparts.erp.domain.OrderDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface OrderDetailRepository extends JpaRepository<OrderDetail, Long> {

    /**
     * 订单明细检索：按零件名模糊 + 下单时间区间过滤，返回明细及其订单。
     */
    @Query("""
            select d from OrderDetail d
              join fetch d.order o
              join fetch d.part p
             where (:partName is null or p.name like concat('%', :partName, '%'))
               and (:start is null or o.orderTime >= :start)
               and (:end is null or o.orderTime < :end)
             order by o.orderTime desc, d.id asc
            """)
    List<OrderDetail> searchDetails(@Param("partName") String partName,
                                    @Param("start") LocalDateTime start,
                                    @Param("end") LocalDateTime end);
}
