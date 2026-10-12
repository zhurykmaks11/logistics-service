package org.example.logisticsservice.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.logisticsservice.domain.Shipment;
import org.example.logisticsservice.dto.CreateShipmentDto;
import org.example.logisticsservice.dto.ShipmentResponseDto;
import org.example.logisticsservice.dto.UpdateShipmentDto;
import org.example.logisticsservice.dto.UpdateStatusDto;
import org.example.logisticsservice.exception.DuplicateTrackingNumberException;
import org.example.logisticsservice.exception.ShipmentNotFoundException;
import org.example.logisticsservice.mapper.ShipmentMapper;
import org.example.logisticsservice.repository.ShipmentRepository;
import org.example.logisticsservice.service.ShipmentService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ShipmentServiceImpl implements ShipmentService {

    private final ShipmentRepository shipmentRepository;
    private final ShipmentMapper shipmentMapper;

    @Override
    @Transactional(readOnly = true)
    public List<ShipmentResponseDto> getAllShipments() {
        log.info("Fetching all shipments");
        return shipmentMapper.toDtoList(shipmentRepository.findAll());
    }

    @Override
    @Transactional(readOnly = true)
    public ShipmentResponseDto getShipmentById(Long id) {
        log.info("Fetching shipment with id: {}", id);
        Shipment shipment = shipmentRepository.findById(id)
                .orElseThrow(() -> new ShipmentNotFoundException("Shipment with id " + id + " not found"));
        return shipmentMapper.toDto(shipment);
    }

    @Override
    @Transactional(readOnly = true)
    public ShipmentResponseDto getShipmentByTrackingNumber(String trackingNumber) {
        log.info("Fetching shipment with tracking number: {}", trackingNumber);
        Shipment shipment = shipmentRepository.findByTrackingNumber(trackingNumber)
                .orElseThrow(() -> new ShipmentNotFoundException("Shipment with tracking number " + trackingNumber + " not found"));
        return shipmentMapper.toDto(shipment);
    }

    @Override
    public ShipmentResponseDto createShipment(CreateShipmentDto dto) {
        log.info("Creating new shipment with tracking number: {}", dto.getTrackingNumber());
        if (shipmentRepository.existsByTrackingNumber(dto.getTrackingNumber())) {
            throw new DuplicateTrackingNumberException("Shipment with tracking number " + dto.getTrackingNumber() + " already exists");
        }
        Shipment shipment = shipmentMapper.toEntity(dto);
        Shipment savedShipment = shipmentRepository.save(shipment);
        log.info("Shipment successfully created with id: {}", savedShipment.getId());
        return shipmentMapper.toDto(savedShipment);
    }

    @Override
    public ShipmentResponseDto updateShipment(Long id, UpdateShipmentDto dto) {
        log.info("Updating shipment with id: {}", id);
        Shipment shipment = shipmentRepository.findById(id)
                .orElseThrow(() -> new ShipmentNotFoundException("Shipment with id " + id + " not found"));
        shipmentMapper.updateEntityFromDto(dto, shipment);
        Shipment updated = shipmentRepository.save(shipment);
        return shipmentMapper.toDto(updated);
    }

    @Override
    public ShipmentResponseDto updateShipmentStatus(Long id, UpdateStatusDto dto) {
        log.info("Updating status for shipment id: {} to {}", id, dto.getStatus());
        Shipment shipment = shipmentRepository.findById(id)
                .orElseThrow(() -> new ShipmentNotFoundException("Shipment with id " + id + " not found"));
        shipment.setStatus(dto.getStatus());
        Shipment updated = shipmentRepository.save(shipment);
        return shipmentMapper.toDto(updated);
    }

    @Override
    public void deleteShipment(Long id) {
        log.info("Deleting shipment with id: {}", id);
        if (!shipmentRepository.existsById(id)) {
            throw new ShipmentNotFoundException("Shipment with id " + id + " not found");
        }
        shipmentRepository.deleteById(id);
        log.info("Shipment with id {} deleted successfully", id);
    }
}
