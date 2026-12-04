package com.willyan.picpay.controller;

import com.willyan.picpay.controller.dto.TransferDto;
import com.willyan.picpay.entity.Transfer;
import com.willyan.picpay.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping("/transfer")
    public ResponseEntity<Transfer> transfer(@RequestBody @Valid  TransferDto transferDto) {
       var resp =  transferService.transfer(transferDto);

       return ResponseEntity.ok(resp);
    }
}
