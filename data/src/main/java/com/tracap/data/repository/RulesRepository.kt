package com.tracap.data.repository

import com.tracap.data.dao.RuleDao
import com.tracap.data.model.BreakpointRule
import com.tracap.data.model.MockRule
import com.tracap.data.model.RewriteRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * CRUD and reactive queries for the traffic-manipulation rules (rewrite, mock, breakpoint). The
 * UI edits rules through here; [com.tracap.data.repository.RuleCodec] maps them to persisted rows.
 */
@Singleton
class RulesRepository @Inject constructor(private val ruleDao: RuleDao) {

    // -- Rewrite --

    fun observeRewrites(): Flow<List<RewriteRule>> =
        ruleDao.observeByType(RuleCodec.TYPE_REWRITE).map { list -> list.map(RuleCodec::toRewrite) }

    suspend fun rewrites(): List<RewriteRule> =
        ruleDao.getByType(RuleCodec.TYPE_REWRITE).map(RuleCodec::toRewrite)

    suspend fun upsert(rule: RewriteRule): Long = ruleDao.insert(RuleCodec.toEntity(rule))

    // -- Mock --

    fun observeMocks(): Flow<List<MockRule>> =
        ruleDao.observeByType(RuleCodec.TYPE_MOCK).map { list -> list.map(RuleCodec::toMock) }

    suspend fun mocks(): List<MockRule> =
        ruleDao.getByType(RuleCodec.TYPE_MOCK).map(RuleCodec::toMock)

    suspend fun upsert(rule: MockRule): Long = ruleDao.insert(RuleCodec.toEntity(rule))

    // -- Breakpoint --

    fun observeBreakpoints(): Flow<List<BreakpointRule>> =
        ruleDao.observeByType(RuleCodec.TYPE_BREAKPOINT).map { list -> list.map(RuleCodec::toBreakpoint) }

    suspend fun breakpoints(): List<BreakpointRule> =
        ruleDao.getByType(RuleCodec.TYPE_BREAKPOINT).map(RuleCodec::toBreakpoint)

    suspend fun upsert(rule: BreakpointRule): Long = ruleDao.insert(RuleCodec.toEntity(rule))

    // -- Shared --

    suspend fun delete(id: Long) = ruleDao.deleteById(id)
}
