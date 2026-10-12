package org.example.logisticsservice.mapper;

import org.example.logisticsservice.domain.Shipment;
import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.dto.UpdateShipmentDto;
import org.mapstruct.*;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ShipmentMapper {

    ShipmentResponseDto toDto(Shipment shipment);

    List<ShipmentResponseDto> toDtoList(List<Shipment> shipments);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "status", constant = "CREATED")
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Shipment toEntity(CreateShipmentDto dto);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "trackingNumber", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void updateEntityFromDto(UpdateShipmentDto dto, @MappingTarget Shipment shipment);
}
