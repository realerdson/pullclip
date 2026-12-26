package com.pullclip.app.domain.usecase

import com.pullclip.app.domain.repository.MediaExtractor
import javax.inject.Inject

class GetExtractorVersionUseCase @Inject constructor(private val extractor: MediaExtractor) {
    suspend operator fun invoke(): String? = extractor.version()
}

class UpdateExtractorUseCase @Inject constructor(private val extractor: MediaExtractor) {
    suspend operator fun invoke(): MediaExtractor.UpdateResult = extractor.update()
}
