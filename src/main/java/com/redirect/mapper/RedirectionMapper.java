package com.redirect.mapper;

import com.redirect.dto.PickupPointDto;
import com.redirect.dto.ReceiptDto;
import com.redirect.entity.PickupPointEntity;
import com.redirect.entity.ReceiptEntity;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

import java.util.List;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface RedirectionMapper {

    PickupPointDto toPickupPointDto(PickupPointEntity point);

    List<PickupPointDto> toPickupPointDtos(List<PickupPointEntity> points);

    ReceiptDto toReceiptDto(ReceiptEntity receipt);
}
