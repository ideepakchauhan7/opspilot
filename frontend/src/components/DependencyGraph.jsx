import {
  ReactFlow,
  Background,
  Controls,
  MarkerType
} from '@xyflow/react'

import '@xyflow/react/style.css'

export default function DependencyGraph({
  graph,
  onSelect
}) {

  const root = graph.service

  const nodes = new Map()

  const edges = []

  function addNode(service, x, y, rootNode = false) {

    if (nodes.has(service.id)) return

    nodes.set(service.id, {
      id: service.id,

      position: { x, y },

      data: {
        label: service.serviceKey
      },

      style: {
        background: rootNode ? '#155e75' : '#1e293b',
        color: '#f1f5f9',
        border: '1px solid #64748b',
        borderRadius: 8,
        width: 170
      }
    })
  }

  function addEdge(consumer, provider) {

    edges.push({
      id: `${consumer}-${provider}`,

      source: consumer,

      target: provider,

      markerEnd: {
        type: MarkerType.ArrowClosed
      }
    })
  }

  addNode(root, 280, 160, true)

  graph.consumers.slice(0, 12).forEach((consumer, index) => {

    addNode(consumer, 0, index * 85)

    addEdge(consumer.id, root.id)
  })

  graph.providers.slice(0, 12).forEach((provider, index) => {

    addNode(provider, 560, index * 85)

    addEdge(root.id, provider.id)
  })

  return (
    <div className="graph">

      <ReactFlow
        key={root.id}
        nodes={[...nodes.values()]}
        edges={edges}
        nodesDraggable={false}
        nodesConnectable={false}
        onNodeClick={(_, node) => onSelect(node.id)}
        fitView
        minZoom={0.1}
        colorMode="dark"
      >
        <Background />
        <Controls />
      </ReactFlow>

    </div>
  )
}