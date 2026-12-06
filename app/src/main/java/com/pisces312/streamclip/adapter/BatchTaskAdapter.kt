package com.pisces312.streamclip.adapter

import android.view.LayoutInflater
import com.pisces312.streamclip.R
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.pisces312.streamclip.databinding.ItemBatchTaskBinding
import com.pisces312.streamclip.model.BatchTaskItem
import com.pisces312.streamclip.model.TaskStatus
import java.io.File

class BatchTaskAdapter(
    private val onRetry: (String) -> Unit,
    private val onCancel: (String) -> Unit,
    private val onOpen: (String) -> Unit
) : ListAdapter<BatchTaskItem, BatchTaskAdapter.ViewHolder>(DiffCallback()) {

    inner class ViewHolder(val binding: ItemBatchTaskBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemBatchTaskBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val task = getItem(position)
        val binding = holder.binding

        val ctx = holder.itemView.context
        binding.tvFileName.text = File(task.inputPath).name
        binding.progressBar.progress = task.progress
        binding.tvStatus.text = when (task.status) {
            TaskStatus.PENDING -> ctx.getString(R.string.task_status_pending)
            TaskStatus.RUNNING -> ctx.getString(R.string.task_status_running, task.progress)
            TaskStatus.PAUSED -> ctx.getString(R.string.task_status_paused)
            TaskStatus.COMPLETED -> ctx.getString(R.string.task_status_completed)
            TaskStatus.FAILED -> ctx.getString(R.string.task_status_failed, task.errorMessage?.let { ": $it" } ?: "")
            TaskStatus.CANCELLED -> ctx.getString(R.string.task_status_cancelled)
        }

        binding.progressBar.isVisible = task.status == TaskStatus.RUNNING || task.status == TaskStatus.PENDING

        // 状态图标按语义配色：完成绿 / 取消橙 / 失败红 / 处理中主题蓝
        val statusColor = when (task.status) {
            TaskStatus.COMPLETED -> com.pisces312.streamclip.R.color.lc_mint
            TaskStatus.FAILED -> com.pisces312.streamclip.R.color.lc_rose
            TaskStatus.CANCELLED -> com.pisces312.streamclip.R.color.lc_amber
            else -> com.pisces312.streamclip.R.color.lc_blue
        }
        // 线性风格自绘图标（语义配色见上方 statusColor）
        binding.ivStatus.setImageResource(
            when (task.status) {
                TaskStatus.COMPLETED -> com.pisces312.streamclip.R.drawable.ic_status_done
                TaskStatus.FAILED -> com.pisces312.streamclip.R.drawable.ic_status_failed
                TaskStatus.CANCELLED -> com.pisces312.streamclip.R.drawable.ic_status_cancel
                TaskStatus.RUNNING, TaskStatus.PENDING -> com.pisces312.streamclip.R.drawable.ic_status_running
                TaskStatus.PAUSED -> com.pisces312.streamclip.R.drawable.ic_status_cancel
            }
        )
        binding.ivStatus.setColorFilter(
            androidx.core.content.ContextCompat.getColor(binding.root.context, statusColor)
        )

        when (task.status) {
            TaskStatus.FAILED -> {
                binding.btnAction.setImageResource(com.pisces312.streamclip.R.drawable.ic_status_failed)
                binding.btnAction.setColorFilter(
                    androidx.core.content.ContextCompat.getColor(binding.root.context, com.pisces312.streamclip.R.color.lc_rose)
                )
                binding.btnAction.setOnClickListener { onRetry(task.id) }
                binding.btnAction.isVisible = true
            }
            TaskStatus.RUNNING, TaskStatus.PENDING -> {
                binding.btnAction.setImageResource(com.pisces312.streamclip.R.drawable.ic_status_cancel)
                binding.btnAction.setColorFilter(
                    androidx.core.content.ContextCompat.getColor(binding.root.context, com.pisces312.streamclip.R.color.lc_amber)
                )
                binding.btnAction.setOnClickListener { onCancel(task.id) }
                binding.btnAction.isVisible = true
            }
            TaskStatus.COMPLETED -> {
                binding.btnAction.setImageResource(com.pisces312.streamclip.R.drawable.ic_status_video)
                binding.btnAction.setColorFilter(
                    androidx.core.content.ContextCompat.getColor(binding.root.context, com.pisces312.streamclip.R.color.lc_mint)
                )
                binding.btnAction.setOnClickListener { onOpen(task.outputPath) }
                binding.btnAction.isVisible = true
            }
            else -> {
                binding.btnAction.isVisible = false
            }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<BatchTaskItem>() {
        override fun areItemsTheSame(old: BatchTaskItem, new: BatchTaskItem) = old.id == new.id
        override fun areContentsTheSame(old: BatchTaskItem, new: BatchTaskItem) = old == new
    }
}
